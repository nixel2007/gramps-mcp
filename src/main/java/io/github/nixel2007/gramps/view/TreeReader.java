package io.github.nixel2007.gramps.view;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.Gramps;
import io.github.nixel2007.gramps.api.GrampsTree;
import io.github.nixel2007.gramps.api.RecordId;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.view.PersonView.EventView;
import io.github.nixel2007.gramps.view.PersonView.NoteView;
import io.github.nixel2007.gramps.view.PersonView.ParentsView;
import io.github.nixel2007.gramps.view.PersonView.Relative;
import io.github.nixel2007.gramps.view.PersonView.SpouseView;
import io.github.nixel2007.gramps.view.RecordView.KeptInView;
import io.github.nixel2007.gramps.view.RecordView.ParticipantView;
import io.github.nixel2007.gramps.view.RecordView.WithinView;
import io.github.nixel2007.gramps.view.SearchView.FoundView;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Turns records of Gramps Web into what an agent and a person can read.
 */
@Component
public class TreeReader {

	private static final int PAGE_SIZE = 20;

	private static final int USERS_ON_PAGE = 50;

	private static final List<String> CONFIDENCE = List.of("Very Low", "Low", "Normal", "High", "Very High");

	private final GrampsTree tree;

	TreeReader(GrampsTree tree) {
		this.tree = tree;
	}

	public PersonView person(String text) {
		RecordId id = RecordId.parse(text, RecordType.PERSON);
		Gramps.Entry entry = this.tree.read(id);
		Gramps.Profile person = entry.profile();
		id.requireName(Names.person(person), Names.others(entry));
		Map<String, Gramps.Entry> citations = citations(entry);
		return new PersonView(Names.withId(entry.grampsId(), Names.person(person)), sex(person),
				Names.orNull(Names.othersWithKinds(entry)), events(entry, citations), parents(person),
				Names.orNull(person.families().stream().map((family) -> spouse(family, entry.grampsId())).toList()),
				sources(entry.citationList(), citations), notes(entry), media(entry), attributes(entry),
				links(entry));
	}

	public FamilyView family(String text) {
		RecordId id = RecordId.parse(text, RecordType.FAMILY);
		Gramps.Entry entry = this.tree.read(id);
		Gramps.Profile family = entry.profile();
		id.requireName(Names.family(family), List.of());
		Map<String, Gramps.Entry> citations = citations(entry);
		return new FamilyView(Names.withId(entry.grampsId(), Names.family(family)), family.relationship(),
				relative(family.father()), relative(family.mother()), relatives(family.children()),
				events(entry, citations), sources(entry.citationList(), citations), notes(entry), media(entry),
				attributes(entry));
	}

	public RecordView record(String text, RecordType type, int usedInPage) {
		RecordId id = (type != null) ? RecordId.parse(text, type) : RecordId.parse(text);
		if (id.type() == RecordType.PERSON || id.type() == RecordType.FAMILY) {
			throw new IllegalArgumentException(
					id.id() + " is " + id.type().withArticle() + ": read it with get_" + id.type().label() + ".");
		}
		Gramps.Entry entry = this.tree.read(id);
		Gramps.Profile profile = entry.profile();
		// A person sees only the kind of an event next to its ID
		id.requireName(Names.record(entry), Stream.ofNullable(entry.type()).toList());
		Gramps.SourceProfile source = profile.source();
		List<String> users = users(entry);
		if (usedInPage < 1) {
			throw new IllegalArgumentException("Pages are counted from 1.");
		}
		return new RecordView(Names.withId(entry.grampsId(), Names.record(entry)), id.type(),
				(entry.type() != null) ? entry.type() : profile.type(), Names.textOrNull(profile.date()),
				Names.textOrNull(profile.place()), Names.textOrNull(entry.description()),
				Names.textOrNull(entry.author()), Names.textOrNull(entry.pubinfo()),
				(source != null) ? Names.withId(source.grampsId(), source.title()) : null,
				Names.textOrNull(entry.page()), confidence(entry), coordinates(entry), entry.mime(),
				(entry.text() != null) ? entry.text().string() : null,
				Names.orNull(profile.directParentPlaces()
					.stream()
					.map((parent) -> new WithinView(Names.withId(parent.place().grampsId(), parent.place().name()),
							Names.textOrNull(parent.dateStr())))
					.toList()),
				Names.orNull(profile.parentPlaces()
					.stream()
					.map((place) -> Names.withId(place.grampsId(), place.name()))
					.toList()),
				repositories(entry), participants(profile), sources(entry.citationList(), citations(entry)), notes(entry), media(entry),
				attributes(entry), links(entry),
				Names.orNull(users.stream().skip((usedInPage - 1L) * USERS_ON_PAGE).limit(USERS_ON_PAGE).toList()),
				(users.size() > USERS_ON_PAGE) ? users.size() : null);
	}

	/**
	 * Finds a record and checks its name without reading everything around it.
	 * @param type null if the ID tells it
	 */
	public Known find(String text, RecordType type) {
		RecordId id = (type != null) ? RecordId.parse(text, type) : RecordId.parse(text);
		Gramps.Entry entry = this.tree.readBriefly(id);
		id.requireName(name(id.type(), entry), (id.type() == RecordType.PERSON) ? Names.others(entry)
				: Stream.ofNullable(entry.type()).toList());
		return known(id.type(), entry);
	}

	/**
	 * @return all records of this kind with this ID
	 */
	public List<Known> withId(RecordType type, String id) {
		return this.tree.withId(type, id).stream().map((entry) -> known(type, entry)).toList();
	}

	private static Known known(RecordType type, Gramps.Entry entry) {
		return new Known(type, entry.grampsId(), entry.handle(), Names.withId(entry.grampsId(), name(type, entry)));
	}

	private static String name(RecordType type, Gramps.Entry entry) {
		return switch (type) {
			case PERSON -> Names.person(entry.profile());
			case FAMILY -> Names.family(entry.profile());
			default -> Names.record(entry);
		};
	}

	/**
	 * @return records that are in the tree, by handle
	 */
	public Map<String, Known> known(RecordType type, Set<String> handles) {
		Map<String, Known> known = new LinkedHashMap<>();
		this.tree.read(type, handles).forEach((handle, entry) -> known.put(handle, known(type, entry)));
		return known;
	}

	/**
	 * @return records that link to this one
	 */
	public List<Known> users(Known record) {
		return users(record.type(), Set.of(record.handle()));
	}

	/**
	 * @return records that link to any of these
	 */
	public List<Known> users(RecordType type, Set<String> handles) {
		return users(this.tree.readWithUsers(type, handles).values());
	}

	/**
	 * @return records that have any of these tags
	 */
	public List<Known> tagUsers(Set<String> tags) {
		return users(this.tree.readTagsWithUsers(tags).values());
	}

	/**
	 * @return those of the tags that are in the tree
	 */
	public Set<String> knownTags(Set<String> tags) {
		return this.tree.readTagsWithUsers(tags).keySet();
	}

	private List<Known> users(Collection<Gramps.Entry> used) {
		Map<RecordType, Set<String>> users = new EnumMap<>(RecordType.class);
		used.forEach((entry) -> entry.backlinks()
			.forEach((kind, links) -> users
				.computeIfAbsent(RecordType.valueOf(kind.toUpperCase(Locale.ROOT)), (key) -> new LinkedHashSet<>())
				.addAll(links)));
		return users.entrySet()
			.stream()
			.flatMap((kind) -> known(kind.getKey(), kind.getValue()).values().stream())
			.toList();
	}

	/**
	 * @return handles of events, citations, notes and media files of a record, by their kind
	 */
	public Map<RecordType, Set<String>> attached(Known record) {
		Gramps.Entry entry = this.tree.read(new RecordId(record.type(), record.id(), null));
		Gramps.Extended extended = entry.extended();
		return Map.of(RecordType.EVENT, handles(extended.events()), RecordType.CITATION, handles(extended.citations()),
				RecordType.NOTE, handles(extended.notes()), RecordType.MEDIA, handles(extended.media()));
	}

	/**
	 * @return the same for many citations at once
	 */
	public Map<RecordType, Set<String>> attachedToCitations(Set<String> citations) {
		Collection<Gramps.Entry> entries = this.tree.read(RecordType.CITATION, citations).values();
		return Map.of(RecordType.NOTE,
				entries.stream().flatMap((entry) -> entry.noteList().stream()).collect(Collectors.toSet()),
				RecordType.MEDIA, entries.stream()
					.flatMap((entry) -> entry.mediaList().stream())
					.map(Gramps.MediaRef::ref)
					.collect(Collectors.toSet()));
	}

	private static Set<String> handles(List<Gramps.Entry> records) {
		return records.stream()
			.map(Gramps.Entry::handle)
			.filter(Objects::nonNull)
			.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/**
	 * @return those of the records that no other record links to
	 */
	public List<String> unused(RecordType type, Set<String> handles) {
		return this.tree.readWithUsers(type, handles)
			.values()
			.stream()
			.filter((entry) -> entry.backlinks().values().stream().allMatch(List::isEmpty))
			.map((entry) -> label(type, entry))
			.toList();
	}

	/**
	 * @return IDs and names of the records that are in the tree, by handle
	 */
	public Map<String, String> labels(RecordType type, Set<String> handles) {
		Map<String, String> labels = new LinkedHashMap<>();
		this.tree.read(type, handles).forEach((handle, entry) -> labels.put(handle, label(type, entry)));
		return labels;
	}

	/**
	 * Events have only their kind here, as in the lists of people.
	 */
	private static String label(RecordType type, Gramps.Entry entry) {
		return (type == RecordType.EVENT) ? Names.withId(entry.grampsId(), entry.type()) : known(type, entry).record();
	}

	/**
	 * @param names the main one and the others, as a given name and a surname
	 * @param parentFamilies handles
	 */
	public record Namesake(Relative person, String sex, List<Gramps.Name> names, String birth, String death,
			List<String> parentFamilies) {
	}

	/**
	 * @return everybody in the tree, to compare them with each other
	 */
	public List<Namesake> everybody() {
		return this.tree.people().stream().map(TreeReader::namesake).toList();
	}

	private static Namesake namesake(Gramps.Entry entry) {
		Gramps.Profile person = entry.profile();
		Gramps.Name main = new Gramps.Name(null, person.nameGiven(),
				List.of(new Gramps.Surname(null, person.nameSurname())), null);
		return new Namesake(relative(person), sex(person),
				Stream.concat(Stream.of(main), entry.alternateNames().stream()).toList(), date(person.birth()),
				date(person.death()), entry.parentFamilyList());
	}

	private static String date(Gramps.Profile event) {
		return (event != null) ? Names.textOrNull(event.date()) : null;
	}

	/**
	 * @return the same as the tools show for the record
	 */
	public Object view(RecordType type, String id) {
		return switch (type) {
			case PERSON -> person(id);
			case FAMILY -> family(id);
			default -> record(id, type, 1);
		};
	}

	/**
	 * @param record the ID with the name
	 */
	public record Known(RecordType type, String id, String handle, String record) {
	}

	public SearchView search(String query, RecordType type, int page) {
		if (page < 1) {
			throw new IllegalArgumentException("Pages are counted from 1.");
		}
		GrampsTree.Page answer = this.tree.search(query, type, page, PAGE_SIZE);
		return new SearchView(answer.total(), page, answer.found().stream().map(TreeReader::found).toList());
	}

	private static FoundView found(Gramps.Found found) {
		Gramps.Entry entry = found.object();
		Gramps.Profile profile = entry.profile();
		String record = Names.withId(entry.grampsId(), Names.record(entry));
		if (profile == null) {
			return new FoundView(found.objectType(), record, null, null, null, null);
		}
		return new FoundView(found.objectType(), record, Names.textOrNull(profile.date()),
				Names.textOrNull(profile.place()), Names.when(profile.birth()), Names.when(profile.death()));
	}

	/**
	 * Gramps Web shows events of a person or a family without IDs, but in the same order in
	 * which it lists the records themselves.
	 */
	private static List<EventView> events(Gramps.Entry entry, Map<String, Gramps.Entry> citations) {
		List<Gramps.Entry> records = entry.extended().events();
		List<Gramps.Profile> shown = entry.profile().events();
		List<EventView> events = new ArrayList<>();
		for (int i = 0; i < records.size(); i++) {
			Gramps.Entry record = records.get(i);
			Gramps.Profile event = shown.get(i);
			events.add(new EventView(Names.withId(record.grampsId(), record.type()), Names.textOrNull(event.date()),
					Names.textOrNull(event.place()), event.role(), Names.textOrNull(record.description()),
					sources(record.citationList(), citations)));
		}
		return Names.orNull(events);
	}

	private static List<ParentsView> parents(Gramps.Profile person) {
		return Names.orNull(
				Stream.concat(Stream.ofNullable(person.primaryParentFamily()), person.otherParentFamilies().stream())
					.filter((family) -> family.grampsId() != null)
					.map((family) -> new ParentsView(Names.withId(family.grampsId(), Names.family(family)),
							relative(family.father()), relative(family.mother()),
							relatives(family.children()
								.stream()
								.filter((child) -> !Objects.equals(child.grampsId(), person.grampsId()))
								.toList())))
					.toList());
	}

	private static SpouseView spouse(Gramps.Profile family, String person) {
		Gramps.Profile spouse = (family.father() != null && person.equals(family.father().grampsId()))
				? family.mother() : family.father();
		return new SpouseView(Names.withId(family.grampsId(), Names.family(family)), family.relationship(),
				relative(spouse), Names.when(family.marriage()), relatives(family.children()));
	}

	private static List<Relative> relatives(List<Gramps.Profile> people) {
		return Names.orNull(people.stream().map(TreeReader::relative).toList());
	}

	private static Relative relative(Gramps.Profile person) {
		return (person != null && person.grampsId() != null)
				? new Relative(Names.withId(person.grampsId(), Names.person(person)), Names.when(person.birth()),
						Names.when(person.death()))
				: null;
	}

	/**
	 * Citations of the record and of its events. The record itself has only their handles.
	 */
	private Map<String, Gramps.Entry> citations(Gramps.Entry entry) {
		Set<String> handles = new LinkedHashSet<>(entry.citationList());
		entry.extended().events().forEach((event) -> handles.addAll(event.citationList()));
		return this.tree.read(RecordType.CITATION, handles);
	}

	private static List<String> sources(List<String> handles, Map<String, Gramps.Entry> citations) {
		return Names.orNull(handles.stream()
			.map(citations::get)
			.filter(Objects::nonNull)
			.map((citation) -> Names.withId(citation.grampsId(), Names.citation(citation.profile())))
			.toList());
	}

	private static List<NoteView> notes(Gramps.Entry entry) {
		return Names.orNull(entry.extended()
			.notes()
			.stream()
			.map((note) -> new NoteView(Names.withId(note.grampsId(), Names.record(note)), note.type()))
			.toList());
	}

	private static List<String> media(Gramps.Entry entry) {
		return Names.orNull(entry.extended()
			.media()
			.stream()
			.map((file) -> Names.withId(file.grampsId(), Names.record(file)))
			.toList());
	}

	private static List<KeptInView> repositories(Gramps.Entry source) {
		List<Gramps.Repository> records = source.extended().repositories();
		return Names.orNull(IntStream.range(0, records.size())
			.mapToObj((i) -> new KeptInView(Names.withId(records.get(i).grampsId(), records.get(i).name()),
					Names.textOrNull(source.reporefList().get(i).callNumber())))
			.toList());
	}

	private static List<String> attributes(Gramps.Entry entry) {
		return Names.orNull(entry.attributeList()
			.stream()
			.map((attribute) -> attribute.type() + ": " + attribute.value())
			.toList());
	}

	private static List<String> links(Gramps.Entry entry) {
		return Names.orNull(entry.urls()
			.stream()
			.map((url) -> StringUtils.hasText(url.desc()) ? url.path() + " " + url.desc() : url.path())
			.toList());
	}

	private static List<ParticipantView> participants(Gramps.Profile event) {
		if (event.participants() == null) {
			return null;
		}
		return Names.orNull(Stream
			.concat(event.participants()
				.people()
				.stream()
				.map((one) -> new ParticipantView(Names.withId(one.person().grampsId(), Names.person(one.person())),
						null, one.role())),
					event.participants()
						.families()
						.stream()
						.map((one) -> new ParticipantView(null,
								Names.withId(one.family().grampsId(), Names.family(one.family())), one.role())))
			.toList());
	}

	/**
	 * The records have IDs, and what Gramps Web shows for them has names.
	 */
	private static List<String> users(Gramps.Entry entry) {
		List<String> users = new ArrayList<>();
		entry.extended().backlinks().forEach((kind, records) -> {
			List<Gramps.Profile> shown = entry.profile().references().getOrDefault(kind, List.of());
			for (int i = 0; i < records.size(); i++) {
				Gramps.Entry user = records.get(i);
				users.add(Names.withId(user.grampsId(),
						(i < shown.size()) ? Names.profile(shown.get(i)) : Names.record(user)));
			}
		});
		return users;
	}

	private static String sex(Gramps.Profile person) {
		return switch (person.sex()) {
			case "M" -> "male";
			case "F" -> "female";
			case "X" -> "other";
			default -> "unknown";
		};
	}

	private static String confidence(Gramps.Entry citation) {
		Integer level = citation.confidence();
		return (level != null && level >= 0 && level < CONFIDENCE.size()) ? CONFIDENCE.get(level) : null;
	}

	private static String coordinates(Gramps.Entry place) {
		if (!StringUtils.hasText(place.lat()) && !StringUtils.hasText(place.longitude())) {
			return null;
		}
		return (StringUtils.hasText(place.lat()) ? place.lat() : "?") + ", "
				+ (StringUtils.hasText(place.longitude()) ? place.longitude() : "?");
	}

}

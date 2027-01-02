package io.github.nixel2007.gramps.history;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.GrampsTree;
import io.github.nixel2007.gramps.api.RecordChange;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.edit.ChangeView.Change;
import io.github.nixel2007.gramps.edit.Changes;
import io.github.nixel2007.gramps.edit.DateText;
import io.github.nixel2007.gramps.view.TreeReader;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Makes records readable that are known only as Gramps stores them. That is all that the
 * history has, and the only thing that is left of a deleted record.
 */
@Component
public class RecordTexts {

	private static final Map<String, RecordType> LINKS = RecordLinks.FIELDS;

	/**
	 * What names, attributes, links and other parts of a record may have of their own.
	 */
	private static final Map<RecordType, String> OF_PARTS = new EnumMap<>(
			Map.of(RecordType.CITATION, "sources", RecordType.NOTE, "notes"));

	/**
	 * The same words that the other tools use. A field without one keeps its own name.
	 */
	private static final Map<String, String> FIELDS = Map.ofEntries(Map.entry("primary_name", "name"),
			Map.entry("lds_ord_list", "ordinances"), Map.entry("tag_list", "tags"),
			Map.entry("alternate_names", "otherNames"), Map.entry("gender", "sex"),
			Map.entry("father_handle", "father"), Map.entry("mother_handle", "mother"),
			Map.entry("child_ref_list", "children"), Map.entry("person_ref_list", "associations"),
			Map.entry("family_list", "families"), Map.entry("parent_family_list", "parents"),
			Map.entry("event_ref_list", "events"), Map.entry("citation_list", "sources"),
			Map.entry("note_list", "notes"), Map.entry("media_list", "media"), Map.entry("placeref_list", "within"),
			Map.entry("source_handle", "source"), Map.entry("reporef_list", "repositories"),
			Map.entry("attribute_list", "attributes"), Map.entry("urls", "links"), Map.entry("type", "kind"),
			Map.entry("place_type", "kind"), Map.entry("desc", "description"), Map.entry("pubinfo", "publication"),
			Map.entry("alt_names", "otherNames"), Map.entry("address_list", "addresses"),
			Map.entry("lat", "latitude"), Map.entry("long", "longitude"), Map.entry("path", "file"));

	/**
	 * Gramps works these out itself.
	 */
	private static final Set<String> TECHNICAL = Set.of("_class", "handle", "change", "birth_ref_index",
			"death_ref_index", "format", "checksum", "thumb");

	/**
	 * Gramps Web does not name tags by their handles.
	 */
	private static final String TAGS = "tag_list";

	private static final Map<String, String> KINDS = Map.of("EventType", "event_types", "EventRoleType",
			"event_role_types", "AttributeType", "attribute_types", "SrcAttributeType", "source_attribute_types",
			"ChildRefType", "child_reference_types", "FamilyRelType", "family_relation_types", "NameType", "name_types",
			"NoteType", "note_types", "PlaceType", "place_types", "RepositoryType", "repository_types");

	/**
	 * What goes without saying next to a linked record.
	 */
	private static final Set<String> USUAL = Set.of("Primary", "Family", "Birth");

	private static final List<String> SEXES = List.of("female", "male", "unknown", "other");

	private static final int MAX_NAME_LENGTH = 80;

	private final TreeReader reader;

	private final GrampsTree tree;

	/**
	 * Names of kinds by their numbers, for each list of Gramps Web.
	 */
	private final Map<String, Map<String, String>> kindNames = new ConcurrentHashMap<>();

	public RecordTexts(TreeReader reader, GrampsTree tree) {
		this.reader = reader;
		this.tree = tree;
	}

	/**
	 * @param changes everything that is going to be written, so that the records can name each
	 * other even if they are not in the tree any more
	 */
	public Texts of(Collection<RecordChange> changes) {
		return new Texts(changes);
	}

	public final class Texts {

		/**
		 * IDs with names by handle.
		 */
		private final Map<String, String> records = new HashMap<>();

		private Texts(Collection<RecordChange> changes) {
			RecordLinks linked = new RecordLinks();
			changes.forEach((change) -> collectLinks(change, linked));
			linked.removeAll(changes.stream().map(RecordChange::handle).toList());
			linked.handles()
				.forEach((type, handles) -> this.records.putAll(RecordTexts.this.reader.labels(type, handles)));
			// Names of families and citations are made of others
			changes.stream().filter((change) -> !isComposed(change)).forEach(this::remember);
			changes.stream().filter(Texts::isComposed).forEach(this::remember);
		}

		private static boolean isComposed(RecordChange change) {
			return change.type() == RecordType.FAMILY || change.type() == RecordType.CITATION;
		}

		private void remember(RecordChange change) {
			// The latest edit comes first
			this.records.putIfAbsent(change.handle(), record(change));
		}

		/**
		 * @return the ID and the name that the record had after the change
		 */
		public String record(RecordChange change) {
			return joined(" ", change.grampsId(), name(change));
		}

		public List<String> records(Stream<RecordChange> changes) {
			return changes.map(this::record).toList();
		}

		/**
		 * @return empty for a record that is new or gone
		 */
		public List<Change> changes(RecordChange change) {
			if (change.isNew() || change.isGone()) {
				return List.of();
			}
			return changedFields(change).stream()
				.flatMap((field) -> changes(field, change.before().get(field), change.after().get(field)).stream())
				.toList();
		}

		private List<Change> changes(String field, Object before, Object after) {
			String name = FIELDS.getOrDefault(field, field);
			List<Change> changes = new ArrayList<>(Changes.between(name, lines(field, before), lines(field, after)));
			RecordLinks old = new RecordLinks();
			old.addAll(before);
			RecordLinks current = new RecordLinks();
			current.addAll(after);
			OF_PARTS.forEach((type, kind) -> changes
				.addAll(Changes.between(name + ": " + kind, labels(old, type), labels(current, type))));
			if (changes.isEmpty() && !(isNothing(before) && isNothing(after))) {
				changes.add(new Change(name, null, "details that are not shown here"));
			}
			return changes;
		}

		private List<String> labels(RecordLinks links, RecordType type) {
			return links.handles().getOrDefault(type, Set.of()).stream().map(this::recordOf).toList();
		}

		private String name(RecordChange change) {
			Map<String, Object> record = change.latest();
			return switch (change.type()) {
				case PERSON -> text(record.get("primary_name"));
				case FAMILY -> joined(" & ", nameOf(record.get("father_handle")), nameOf(record.get("mother_handle")));
				case EVENT -> text(record.get("type"));
				case PLACE, REPOSITORY -> text(record.get("name"));
				case SOURCE -> text(record.get("title"));
				case CITATION -> joined(", ", nameOf(record.get("source_handle")), text(record.get("page")));
				// Other names are whole, because the tools compare them with the tree by words
				case NOTE -> shortened(text(record.get("text")));
				case MEDIA -> text(record.get("desc"));
				case null -> change.kind() + " " + text(record.get("name"));
			};
		}

		/**
		 * @return the name of another record without its ID
		 */
		private String nameOf(Object handle) {
			String record = (handle != null) ? this.records.get(handle) : null;
			return (record != null && record.contains(" ")) ? record.substring(record.indexOf(' ') + 1) : record;
		}

		private List<String> lines(String field, Object value) {
			return ((value instanceof List<?> list) ? list.stream() : Stream.ofNullable(value))
				.map((one) -> line(field, one))
				.filter(StringUtils::hasText)
				.toList();
		}

		private String line(String field, Object value) {
			if ("gender".equals(field)) {
				return SEXES.get(((Number) value).intValue());
			}
			if (TAGS.equals(field)) {
				return null;
			}
			if (LINKS.containsKey(field)) {
				return link(value);
			}
			if ("alternate_names".equals(field) && value instanceof Map<?, ?> name) {
				return text(name) + " (" + text(name.get("type")) + ")";
			}
			return text(value);
		}

		private String link(Object value) {
			if (!(value instanceof Map<?, ?> link)) {
				return recordOf(value);
			}
			String details = Stream.of("role", "frel", "mrel", "rel", "call_number", "date")
				.map((field) -> text(link.get(field)))
				.filter((detail) -> StringUtils.hasText(detail) && !USUAL.contains(detail))
				.distinct()
				.collect(Collectors.joining(", "));
			return joined(", ", recordOf(link.get("ref")), details);
		}

		private String recordOf(Object handle) {
			if (!StringUtils.hasText((String) handle)) {
				return null;
			}
			return this.records.getOrDefault(handle, "a record that is not in the tree any more");
		}

		/**
		 * @return null or an empty text if there is nothing to tell
		 */
		private String text(Object value) {
			return switch (value) {
				case null -> null;
				case Boolean flag -> flag ? "yes" : null;
				case Collection<?> list -> joined(", ", list.stream().map(this::text).toArray(String[]::new));
				case Map<?, ?> part -> part(part);
				default -> value.toString();
			};
		}

		private String part(Map<?, ?> part) {
			String kind = Objects.toString(part.get("_class"), "");
			if (kind.endsWith("Type") && part.containsKey("value")) {
				return kind(kind, part);
			}
			return switch (kind) {
				case "Date" -> DateText.text(part);
				case "StyledText" -> text(part.get("string"));
				case "Name" -> joined(" ", text(part.get("first_name")), surnames(part), text(part.get("suffix")));
				case "PlaceName" -> text(part.get("value"));
				case "Attribute", "SrcAttribute" -> text(part.get("type")) + ": " + text(part.get("value"));
				case "Url" -> joined(" ", text(part.get("path")), text(part.get("desc")));
				case "LdsOrd" ->
					joined(", ", details(part), recordOf(part.get("place")), recordOf(part.get("famc")));
				default -> details(part);
			};
		}

		private String details(Map<?, ?> part) {
			return joined(", ",
					part.entrySet()
						.stream()
						.filter((field) -> !TECHNICAL.contains(field.getKey()) && !LINKS.containsKey(field.getKey()))
						.map((field) -> text(field.getValue()))
						.toArray(String[]::new));
		}

		private String surnames(Map<?, ?> name) {
			return ((List<?>) name.get("surname_list")).stream()
				.map(Map.class::cast)
				.map((surname) -> joined(" ", text(surname.get("prefix")), text(surname.get("surname"))))
				.collect(Collectors.joining(" "));
		}

		/**
		 * Gramps keeps a word only for the kinds that people have added themselves.
		 */
		private String kind(String kind, Map<?, ?> type) {
			String own = text(type.get("string"));
			String list = KINDS.get(kind);
			if (StringUtils.hasText(own) || list == null) {
				return own;
			}
			return RecordTexts.this.kindNames.computeIfAbsent(list, RecordTexts.this.tree::kinds)
				.get(text(type.get("value")));
		}

	}

	private static void collectLinks(RecordChange change, RecordLinks linked) {
		List<String> fields = new ArrayList<>(List.of("father_handle", "mother_handle", "source_handle"));
		if (!change.isNew() && !change.isGone()) {
			fields.addAll(changedFields(change));
		}
		for (String field : fields) {
			RecordType type = LINKS.get(field);
			if (type != null) {
				linked.add(type, change.before().get(field));
				linked.add(type, change.after().get(field));
			}
			linked.addAll(change.before().get(field));
			linked.addAll(change.after().get(field));
		}
	}

	/**
	 * Old records may have no field at all where new ones have an empty list.
	 */
	private static boolean isNothing(Object value) {
		return value == null || "".equals(value) || Boolean.FALSE.equals(value)
				|| (value instanceof Collection<?> list && list.isEmpty());
	}

	private static List<String> changedFields(RecordChange change) {
		return change.after()
			.keySet()
			.stream()
			.filter((field) -> !TECHNICAL.contains(field)
					&& !Objects.equals(change.before().get(field), change.after().get(field)))
			.toList();
	}

	private static String joined(String separator, String... parts) {
		return Stream.of(parts).filter(StringUtils::hasText).collect(Collectors.joining(separator));
	}

	private static String shortened(String name) {
		if (name == null) {
			return null;
		}
		String line = name.strip().replaceAll("\\s+", " ");
		return (line.length() <= MAX_NAME_LENGTH) ? line : line.substring(0, MAX_NAME_LENGTH).stripTrailing() + "…";
	}

}

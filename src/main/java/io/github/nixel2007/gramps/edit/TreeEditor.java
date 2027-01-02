package io.github.nixel2007.gramps.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.Draft;
import io.github.nixel2007.gramps.api.GrampsEdits;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.config.AppProperties;
import io.github.nixel2007.gramps.edit.ChangeView.Action;
import io.github.nixel2007.gramps.edit.ChangeView.Change;
import io.github.nixel2007.gramps.view.TreeReader;
import io.github.nixel2007.gramps.view.TreeReader.Known;

import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;

/**
 * Makes an edit and tells what it has changed.
 */
@Component
public class TreeEditor {

	/**
	 * Lists of links that records of a kind have.
	 */
	private static final Map<RecordType, List<RecordType>> ATTACHED = Map.of(RecordType.PERSON,
			List.of(RecordType.EVENT, RecordType.CITATION, RecordType.NOTE, RecordType.MEDIA), RecordType.FAMILY,
			List.of(RecordType.EVENT, RecordType.CITATION, RecordType.NOTE, RecordType.MEDIA), RecordType.EVENT,
			List.of(RecordType.CITATION, RecordType.NOTE, RecordType.MEDIA), RecordType.PLACE,
			List.of(RecordType.CITATION, RecordType.NOTE, RecordType.MEDIA), RecordType.SOURCE,
			List.of(RecordType.NOTE, RecordType.MEDIA), RecordType.CITATION,
			List.of(RecordType.NOTE, RecordType.MEDIA), RecordType.REPOSITORY, List.of(RecordType.NOTE),
			RecordType.MEDIA, List.of(RecordType.CITATION, RecordType.NOTE), RecordType.NOTE, List.of());

	/**
	 * Fields that say nothing new next to the name of a new record.
	 */
	private static final Set<String> OWN_NAME = Set.of("record", "type", "person", "family");

	private final TreeReader reader;

	private final GrampsEdits edits;

	private final Changes changes;

	private final String grampsUrl;

	TreeEditor(TreeReader reader, GrampsEdits edits, Changes changes, AppProperties properties) {
		this.reader = reader;
		this.edits = edits;
		this.changes = changes;
		this.grampsUrl = properties.grampsUrl();
	}

	/**
	 * @param text the ID, usually with the name
	 * @param type null if the ID tells it
	 */
	public Known find(String text, RecordType type) {
		return this.reader.find(text, type);
	}

	public List<Known> find(List<String> texts) {
		return orEmpty(texts).stream().map((text) -> this.reader.find(text, null)).toList();
	}

	public Kinds kinds() {
		return new Kinds(this.edits.kinds());
	}

	/**
	 * @return the handle of the record, or an empty text for an empty one: that clears the
	 * link
	 */
	public String handle(String text, RecordType type) {
		return StringUtils.hasText(text) ? find(text, type).handle() : "";
	}

	public ChangeView change(Known record, Consumer<Draft> edit) {
		return change(record, null, edit);
	}

	/**
	 * @param type the kind of the record
	 * @param kinds null if the edit does not need them
	 */
	public <T extends Draft> ChangeView change(Known record, Class<T> type, Kinds kinds, Consumer<T> edit) {
		return change(record, kinds, (draft) -> edit.accept(type.cast(draft)));
	}

	/**
	 * @param kinds null if the edit does not need them
	 */
	public ChangeView change(Known record, Kinds kinds, Consumer<Draft> edit) {
		Object before = this.reader.view(record.type(), record.id());
		boolean changed = this.edits.change(record.type(), record.handle(), edit);
		return saved(record.type(), record.id(), changed ? Action.CHANGED : Action.UNCHANGED, before, List.of(), kinds);
	}

	/**
	 * Tells what an edit has done to a record that stays in the tree.
	 * @param edit changes the record in its own way
	 */
	public ChangeView changeBy(RecordType type, String id, Action action, Runnable edit) {
		Object before = this.reader.view(type, id);
		edit.run();
		return saved(type, id, action, before, List.of(), null);
	}

	/**
	 * Changes a record together with new ones. If that fails, nothing new stays in the tree.
	 * @param drafts made with {@link #draft}
	 */
	public ChangeView changeWith(Known record, List<? extends Draft> drafts, Kinds kinds, Consumer<Draft> edit) {
		this.edits.requireEditor();
		this.edits.create(drafts);
		try {
			return change(record, kinds, edit);
		}
		catch (RuntimeException ex) {
			deleteQuietly(drafts, ex);
			throw ex;
		}
	}

	/**
	 * Creates records and links others to the last of them. If that fails, nothing new stays
	 * in the tree.
	 * @param drafts made with {@link #draft}
	 * @param others the records to link
	 * @param link gets one of them and the handle of the new record
	 */
	public ChangeView create(RecordType type, List<? extends Draft> drafts, Kinds kinds, List<Known> others,
			BiConsumer<Draft, String> link) {
		if (!others.isEmpty()) {
			this.edits.requireEditor();
		}
		String handle = drafts.getLast().handle;
		String id = this.edits.create(drafts);
		try {
			for (Known other : others) {
				this.edits.change(other.type(), other.handle(), (draft) -> link.accept(draft, handle));
			}
		}
		catch (RuntimeException ex) {
			deleteQuietly(drafts, ex);
			throw ex;
		}
		return saved(type, id, Action.CREATED, null, others, kinds);
	}

	/**
	 * Creates a record and attaches it to others.
	 * @param attachTo null if there are none
	 */
	public ChangeView createAttached(RecordType type, Draft draft, Kinds kinds, List<String> attachTo) {
		Known item = new Known(type, null, draft.handle, "The new record");
		List<Known> owners = find(attachTo);
		owners.forEach((owner) -> requireAttachable(item, owner));
		return create(type, List.of(draft), kinds, owners, (owner, handle) -> attach(owner, item, null));
	}

	/**
	 * Saves a file. If it cannot be described or attached, it does not stay in the tree.
	 */
	public ChangeView createMedia(MediaType type, Resource file, String description, Draft.Date date,
			List<Known> owners) {
		this.edits.requireEditor();
		GrampsEdits.Uploaded uploaded = this.edits.upload(type, file);
		Known item = new Known(RecordType.MEDIA, uploaded.grampsId(), uploaded.handle(), uploaded.grampsId());
		try {
			this.edits.change(RecordType.MEDIA, uploaded.handle(), (draft) -> {
				Draft.Media media = (Draft.Media) draft;
				media.desc = description;
				media.date = date;
			});
			owners.forEach((owner) -> this.edits.change(owner.type(), owner.handle(),
					(draft) -> attach(draft, item, null)));
		}
		catch (RuntimeException ex) {
			try {
				this.edits.delete(RecordType.MEDIA, uploaded.handle());
			}
			catch (RuntimeException failure) {
				ex.addSuppressed(failure);
				throw new IllegalStateException("The file is in the tree as " + uploaded.grampsId()
						+ ", but it could be neither attached nor deleted. Do not send it again.", ex);
			}
			throw ex;
		}
		return saved(RecordType.MEDIA, uploaded.grampsId(), Action.CREATED, null, owners, null);
	}

	/**
	 * Reads the record again to tell what is in the tree now. By this time the edit is made,
	 * so a failure here is not a failure of the edit.
	 * @param before null for a new record
	 * @param others records that got a link to this one
	 */
	private ChangeView saved(RecordType type, String id, Action action, Object before, List<Known> others,
			Kinds kinds) {
		List<String> warnings = new ArrayList<>((kinds != null) ? kinds.warnings() : List.of());
		String record = id;
		List<Change> made = List.of();
		try {
			Object after = this.reader.view(type, id);
			made = ((action == Action.MERGED) ? this.changes.afterMerge(before, after)
					: this.changes.between(before, after))
				.stream()
				.filter((change) -> before != null || !OWN_NAME.contains(change.field()))
				.toList();
			record = this.reader.find(id, type).record();
		}
		catch (RestClientException ex) {
			warnings.add("The edit is saved, do not repeat it. But the record could not be read again: "
					+ ex.getMessage());
		}
		return new ChangeView(record, action, this.grampsUrl + "/" + type.label() + "/" + id, made, null, null,
				others.stream().map(Known::record).toList(), null, warnings);
	}

	private void deleteQuietly(List<? extends Draft> drafts, RuntimeException reason) {
		for (Draft draft : drafts.reversed()) {
			try {
				this.edits.delete(RecordType.valueOf(draft.kind.toUpperCase(java.util.Locale.ROOT)), draft.handle);
			}
			catch (RuntimeException ex) {
				reason.addSuppressed(ex);
			}
		}
	}

	/**
	 * Prepares a new record.
	 */
	public static <T extends Draft> T draft(RecordType type, T draft) {
		String name = type.label();
		draft.kind = StringUtils.capitalize(name);
		draft.handle = UUID.randomUUID().toString().replace("-", "");
		List<RecordType> attached = ATTACHED.get(type);
		draft.eventRefList = attached.contains(RecordType.EVENT) ? new ArrayList<>() : null;
		draft.citationList = attached.contains(RecordType.CITATION) ? new ArrayList<>() : null;
		draft.noteList = attached.contains(RecordType.NOTE) ? new ArrayList<>() : null;
		draft.mediaList = attached.contains(RecordType.MEDIA) ? new ArrayList<>() : null;
		return draft;
	}

	/**
	 * @param to where the item is going to be attached
	 */
	public static void requireAttachable(Known item, Known to) {
		if (!ATTACHED.get(to.type()).contains(item.type())) {
			throw new IllegalArgumentException(
					item.record() + " cannot be attached: it is " + item.type().withArticle() + ", and "
							+ to.type().withArticle() + " does not have a list of those.");
		}
	}

	/**
	 * Does nothing if the item is there already.
	 * @param role of a person in an event; null for the usual one
	 */
	public static void attach(Draft to, Known item, String role) {
		switch (item.type()) {
			case EVENT -> {
				if (to.eventRefList.stream().noneMatch((event) -> event.ref.equals(item.handle()))) {
					to.eventRefList.add(new Draft.EventRef(item.handle(), (role != null) ? role : usualRole(to)));
				}
			}
			case MEDIA -> {
				if (to.mediaList.stream().noneMatch((file) -> file.ref.equals(item.handle()))) {
					to.mediaList.add(new Draft.Ref(item.handle()));
				}
			}
			case CITATION -> addOnce(to.citationList, item.handle());
			default -> addOnce(to.noteList, item.handle());
		}
	}

	static String usualRole(Draft owner) {
		return (owner instanceof Draft.Family) ? "Family" : "Primary";
	}

	private static void addOnce(List<String> list, String handle) {
		if (!list.contains(handle)) {
			list.add(handle);
		}
	}

	/**
	 * The item itself stays in the tree.
	 */
	public static void detach(Draft from, Known item) {
		boolean found = switch (item.type()) {
			case EVENT -> from.eventRefList.removeIf((event) -> event.ref.equals(item.handle()));
			case MEDIA -> from.mediaList.removeIf((file) -> file.ref.equals(item.handle()));
			case CITATION -> from.citationList.remove(item.handle());
			default -> from.noteList.remove(item.handle());
		};
		if (!found) {
			throw new IllegalArgumentException(item.record() + " is not attached to " + from.grampsId + ".");
		}
	}

	/**
	 * @param inputs null if there are none
	 * @return new events, to be created together with their owner
	 */
	public List<Draft.Event> events(List<EventInput> inputs, Kinds kinds) {
		return orEmpty(inputs).stream().map((input) -> event(input, kinds)).toList();
	}

	private Draft.Event event(EventInput input, Kinds kinds) {
		Draft.Event event = draft(RecordType.EVENT, new Draft.Event());
		event.type = kinds.of("event_types", input.type());
		event.date = DateText.parse(StringUtils.hasText(input.date()) ? input.date() : "");
		event.place = handle(input.place(), RecordType.PLACE);
		event.description = input.description();
		event.citationList.addAll(citations(input.sources()));
		return event;
	}

	public static void addEvents(Draft owner, List<Draft.Event> events) {
		events.forEach((event) -> owner.eventRefList.add(new Draft.EventRef(event.handle, usualRole(owner))));
	}

	/**
	 * @param texts null if there are none
	 */
	public List<String> citations(List<String> texts) {
		return orEmpty(texts).stream().map((text) -> find(text, RecordType.CITATION).handle()).toList();
	}

	public static List<Draft> with(List<? extends Draft> first, Draft last) {
		return Stream.concat(first.stream(), Stream.of(last)).map(Draft.class::cast).toList();
	}

	private static <T> List<T> orEmpty(List<T> list) {
		return (list != null) ? list : List.of();
	}

}

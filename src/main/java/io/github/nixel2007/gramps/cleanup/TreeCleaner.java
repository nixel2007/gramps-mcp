package io.github.nixel2007.gramps.cleanup;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.GrampsEdits;
import io.github.nixel2007.gramps.api.GrampsHistory;
import io.github.nixel2007.gramps.api.RecordChange;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.ChangeView.Action;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.history.RecordTexts;
import io.github.nixel2007.gramps.view.FamilyView;
import io.github.nixel2007.gramps.view.PersonView.Relative;
import io.github.nixel2007.gramps.view.TreeReader;
import io.github.nixel2007.gramps.view.TreeReader.Known;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

/**
 * Deletes records and merges duplicates.
 */
@Component
public class TreeCleaner {

	private static final int MAX_RECORDS = 50;

	private static final int MAX_NAMED = 10;

	/**
	 * Gramps Web deletes records of one kind at a time. What links to others goes first.
	 */
	private static final List<RecordType> ORDER = List.of(RecordType.FAMILY, RecordType.PERSON, RecordType.EVENT,
			RecordType.PLACE, RecordType.MEDIA, RecordType.CITATION, RecordType.SOURCE, RecordType.REPOSITORY,
			RecordType.NOTE);

	private final TreeReader reader;

	private final TreeEditor editor;

	private final GrampsEdits edits;

	private final GrampsHistory history;

	private final RecordTexts texts;

	TreeCleaner(TreeReader reader, TreeEditor editor, GrampsEdits edits, GrampsHistory history, RecordTexts texts) {
		this.reader = reader;
		this.editor = editor;
		this.edits = edits;
		this.history = history;
		this.texts = texts;
	}

	/**
	 * @param evenIfUsed whether to delete records that others link to, together with the links
	 */
	public ChangeView delete(List<String> records, boolean evenIfUsed) {
		if (records.isEmpty() || records.size() > MAX_RECORDS) {
			throw new IllegalArgumentException("Give from 1 to " + MAX_RECORDS + " records.");
		}
		Map<String, Known> doomed = new LinkedHashMap<>();
		this.editor.find(records).forEach((record) -> doomed.put(record.handle(), record));
		this.edits.requireEditor();
		List<Known> users = requireUnused(doomed, evenIfUsed);
		// An empty family goes together with its last person, and a citation with its source, so
		// what they have matters too
		Stream<Known> families = users.stream().filter((user) -> user.type() == RecordType.FAMILY);
		Set<String> citations = users.stream()
			.filter((user) -> user.type() == RecordType.CITATION)
			.map(Known::handle)
			.collect(Collectors.toSet());
		Map<RecordType, Set<String>> attached = new EnumMap<>(RecordType.class);
		Stream
			.concat(Stream.concat(doomed.values().stream(), families).map(this.reader::attached),
					Stream.of(this.reader.attachedToCitations(citations)))
			.forEach((kinds) -> kinds
				.forEach((type, handles) -> attached.computeIfAbsent(type, (key) -> new LinkedHashSet<>())
					.addAll(handles)));
		return deleted(RecordChange.merged(delete(doomed)), attached, doomed);
	}

	/**
	 * By this time the records are deleted, so a failure here is not a failure of the
	 * deletion.
	 */
	private ChangeView deleted(List<RecordChange> changes, Map<RecordType, Set<String>> attached,
			Map<String, Known> doomed) {
		try {
			RecordTexts.Texts names = this.texts.of(changes);
			Set<String> gone = changes.stream()
				.filter(RecordChange::isGone)
				.map(RecordChange::handle)
				.collect(Collectors.toSet());
			return ChangeView.ofMany(Action.DELETED, names.records(changes.stream().filter(RecordChange::isGone)),
					null, names.records(changes.stream().filter((change) -> !change.isGone())),
					unused(attached, gone), null);
		}
		catch (RestClientException ex) {
			return ChangeView.ofMany(Action.DELETED, gone(changes, doomed), null, null, null,
					List.of("The records are deleted, do not repeat it. But what is left without them could not be "
							+ "read: " + ex.getMessage()));
		}
	}

	/**
	 * @return deleted records, named without asking Gramps Web
	 */
	private static List<String> gone(List<RecordChange> changes, Map<String, Known> doomed) {
		return changes.stream().filter(RecordChange::isGone).map((change) -> {
			Known record = doomed.get(change.handle());
			return (record != null) ? record.record()
					: change.kind().toLowerCase(Locale.ROOT) + " " + change.grampsId();
		}).toList();
	}

	/**
	 * @return other records that link to these
	 */
	private List<Known> requireUnused(Map<String, Known> doomed, boolean evenIfUsed) {
		List<Known> all = new ArrayList<>();
		List<String> used = new ArrayList<>();
		for (Known record : doomed.values()) {
			List<Known> users = this.reader.users(record)
				.stream()
				.filter((user) -> !doomed.containsKey(user.handle()))
				.toList();
			List<Known> smaller = users.stream().filter((user) -> user.type() == RecordType.PLACE).toList();
			if (record.type() == RecordType.PLACE && !smaller.isEmpty()) {
				throw new IllegalArgumentException("Nothing is deleted. These places are in " + record.record() + ": "
						+ named(smaller) + ". Put them into another place with edit_place first.");
			}
			all.addAll(users);
			if (!users.isEmpty()) {
				used.add(record.record() + " is used by " + named(users));
			}
		}
		if (!used.isEmpty() && !evenIfUsed) {
			throw new IllegalArgumentException("Nothing is deleted, because other records would lose their links. "
					+ String.join(". ", used) + ". Delete them in the same call, or repeat it with evenIfUsed if the "
					+ "links are not needed.");
		}
		return all.stream().distinct().toList();
	}

	private static String named(List<Known> records) {
		String names = records.stream().limit(MAX_NAMED).map(Known::record).collect(Collectors.joining(", "));
		return (records.size() > MAX_NAMED) ? names + " and " + (records.size() - MAX_NAMED) + " more" : names;
	}

	private List<RecordChange> delete(Map<String, Known> doomed) {
		Map<RecordType, List<String>> kinds = doomed.values()
			.stream()
			.collect(Collectors.groupingBy(Known::type, Collectors.mapping(Known::handle, Collectors.toList())));
		List<RecordChange> changes = new ArrayList<>();
		for (RecordType type : ORDER) {
			if (kinds.containsKey(type)) {
				try {
					changes.addAll(this.edits.deleteAll(type, kinds.get(type)));
				}
				catch (RuntimeException ex) {
					throw changes.isEmpty() ? ex : halfDone(changes, doomed, ex);
				}
			}
		}
		return changes;
	}

	private static IllegalStateException halfDone(List<RecordChange> changes, Map<String, Known> doomed,
			RuntimeException reason) {
		return new IllegalStateException("Only a part is deleted: "
				+ String.join(", ", gone(RecordChange.merged(changes), doomed)) + ". Then Gramps Web failed: "
				+ reason.getMessage() + ". Repeat the call for the rest, or undo the deletion with undo_edit.", reason);
	}

	private List<String> unused(Map<RecordType, Set<String>> attached, Set<String> gone) {
		List<String> unused = new ArrayList<>();
		attached.forEach((type, handles) -> {
			handles.removeAll(gone);
			unused.addAll(this.reader.unused(type, handles));
		});
		return unused;
	}

	/**
	 * @param keep the record that stays
	 * @param duplicate the record that gives everything to it and is deleted
	 */
	public ChangeView merge(String keep, String duplicate) {
		Known kept = this.reader.find(keep, null);
		Known gone = this.reader.find(duplicate, null);
		if (kept.type() != gone.type()) {
			throw new IllegalArgumentException(kept.record() + " is " + kept.type().withArticle() + ", and "
					+ gone.record() + " is " + gone.type().withArticle() + ". Only records of one kind are merged.");
		}
		if (kept.handle().equals(gone.handle())) {
			throw new IllegalArgumentException("keep and duplicate are the same record, " + kept.record() + ".");
		}
		Map<String, String> options = (kept.type() == RecordType.FAMILY) ? parents(kept, gone) : Map.of();
		ChangeView merged = this.editor.changeBy(kept.type(), kept.id(), Action.MERGED,
				() -> this.edits.merge(kept.type(), kept.handle(), gone.handle(), options));
		List<String> deleted = deletedByMerge(gone);
		return deleted.isEmpty()
				? merged.withDeleted(List.of(gone.record()))
					.withWarning("Other records, for example a family, may have been deleted together with "
							+ gone.record() + ", but the history does not tell which ones.")
				: merged.withDeleted(deleted);
	}

	/**
	 * Gramps would merge different parents into one person without asking.
	 * @return the parents of the family that stays: perhaps only the duplicate has one of them
	 */
	private Map<String, String> parents(Known kept, Known gone) {
		FamilyView first = this.reader.family(kept.id());
		FamilyView second = this.reader.family(gone.id());
		Map<String, String> parents = new HashMap<>();
		putParent(parents, "phoenix_father_handle", first.father(), second.father());
		putParent(parents, "phoenix_mother_handle", first.mother(), second.mother());
		return parents;
	}

	private void putParent(Map<String, String> parents, String option, Relative first, Relative second) {
		if (first != null && second != null && !first.person().equals(second.person())) {
			throw new IllegalArgumentException("The families have different parents, " + first.person() + " and "
					+ second.person() + ". Merge the people first if they are one person: their families with the same "
					+ "spouse are merged together with them.");
		}
		Relative parent = (first != null) ? first : second;
		if (parent != null) {
			parents.put(option, this.reader.find(parent.person(), RecordType.PERSON).handle());
		}
	}

	/**
	 * Gramps Web does not tell it, but writes it into the history. The last edit of the
	 * duplicate is this merge, while the record that stays may have been changed again. By this
	 * time the records are merged, so a failure here is not a failure of the merge.
	 * @return empty if it is not known
	 */
	private List<String> deletedByMerge(Known gone) {
		try {
			int number = this.history.edits(RecordChange.kind(gone.type()), gone.handle(), 1, 1)
				.edits()
				.getFirst()
				.number();
			List<RecordChange> deleted = this.history.edit(number)
				.map(GrampsHistory.Edit::records)
				.stream()
				.flatMap(List::stream)
				.filter(RecordChange::isGone)
				.toList();
			return this.texts.of(deleted).records(deleted.stream());
		}
		catch (RestClientException ex) {
			return List.of();
		}
	}

}

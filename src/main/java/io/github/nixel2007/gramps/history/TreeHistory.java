package io.github.nixel2007.gramps.history;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.GrampsEdits;
import io.github.nixel2007.gramps.api.GrampsHistory;
import io.github.nixel2007.gramps.api.GrampsHistory.Edit;
import io.github.nixel2007.gramps.api.RecordChange;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.ChangeView.Action;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.history.HistoryView.EditView;
import io.github.nixel2007.gramps.history.HistoryView.EditedView;
import io.github.nixel2007.gramps.view.TreeReader;
import io.github.nixel2007.gramps.view.TreeReader.Known;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

/**
 * Tells what has been done with the tree and undoes it.
 */
@Component
public class TreeHistory {

	private static final int PAGE_SIZE = 10;

	/**
	 * How many records of one edit are listed.
	 */
	private static final int MAX_LISTED = 20;

	private static final int MAX_NAMED = 5;

	/**
	 * What Gramps calls a tag, for which this server has no tools.
	 */
	private static final String TAG = "Tag";

	private final GrampsHistory history;

	private final GrampsEdits edits;

	private final TreeReader reader;

	private final TreeEditor editor;

	private final RecordTexts texts;

	TreeHistory(GrampsHistory history, GrampsEdits edits, TreeReader reader, TreeEditor editor, RecordTexts texts) {
		this.history = history;
		this.edits = edits;
		this.reader = reader;
		this.editor = editor;
		this.texts = texts;
	}

	/**
	 * @param record the ID, usually with the name; null for the whole tree
	 */
	public HistoryView read(String record, int page) {
		if (page < 1) {
			throw new IllegalArgumentException("Pages are counted from 1.");
		}
		GrampsHistory.Page found = (record != null) ? ofRecord(this.reader.find(record, null), page) : ofTree(page);
		RecordTexts.Texts names = this.texts.of(found.edits()
			.stream()
			.filter((edit) -> edit.records() != null)
			.flatMap((edit) -> edit.records().stream())
			.toList());
		return new HistoryView(found.total(), page, found.edits().stream().map((edit) -> view(edit, names)).toList());
	}

	private GrampsHistory.Page ofRecord(Known record, int page) {
		return this.history.edits(RecordChange.kind(record.type()), record.handle(), page, PAGE_SIZE);
	}

	private GrampsHistory.Page ofTree(int page) {
		GrampsHistory.Page brief = this.history.edits(page, PAGE_SIZE);
		return new GrampsHistory.Page(brief.total(),
				brief.edits()
					.stream()
					.map((edit) -> (edit.size() <= MAX_LISTED) ? this.history.edit(edit.number()).orElse(edit) : edit)
					.toList());
	}

	private static EditView view(Edit edit, RecordTexts.Texts names) {
		List<EditedView> records = (edit.records() != null) ? edit.records()
			.stream()
			.map((change) -> new EditedView(names.record(change), action(change), names.changes(change)))
			.toList() : null;
		return new EditView(edit.number(), edit.time().toString(), edit.user(), edit.what(), records,
				(records == null) ? edit.size() : null);
	}

	private static Action action(RecordChange change) {
		if (change.isNew()) {
			return Action.CREATED;
		}
		return change.isGone() ? Action.DELETED : Action.CHANGED;
	}

	/**
	 * Undoes one edit, whoever has made it. Later edits stay, so an edit whose records have
	 * changed since is not undone.
	 */
	public ChangeView undo(int number) {
		Edit edit = this.history.edit(number)
			.orElseThrow(() -> new IllegalArgumentException(
					"There is no edit " + number + ". get_history tells the numbers."));
		if (edit.records() == null) {
			throw new IllegalArgumentException("Edit " + number + " has changed " + edit.size()
					+ " records at once. That is too much to undo here: do it in Gramps Web, on the page with the "
					+ "history.");
		}
		if (edit.records().isEmpty()) {
			throw new IllegalArgumentException("There is nothing to undo in edit " + number
					+ ": Gramps Web does not know the records before and after it.");
		}
		this.edits.requireEditor();
		requireNotUsed(edit);
		requireLinkedRecords(edit);
		requireFreeIds(edit);
		RecordChange change = edit.records().getFirst();
		if (edit.records().size() == 1 && isReadable(change)) {
			return this.editor.changeBy(change.type(), change.grampsId(), Action.UNDONE, () -> undo(edit));
		}
		List<RecordChange> done = RecordChange.merged(undo(edit));
		// By this time the edit is undone, so a failure here is not a failure of the undo
		try {
			return undone(done, this.texts.of(done)::record, null);
		}
		catch (RestClientException ex) {
			return undone(done, RecordChange::label,
					List.of("The edit is undone, do not repeat it. But the names of the records could not be read: "
							+ ex.getMessage()));
		}
	}

	private static ChangeView undone(List<RecordChange> done, Function<RecordChange, String> name,
			List<String> warnings) {
		Map<Action, List<String>> names = done.stream()
			.collect(Collectors.groupingBy(TreeHistory::action, Collectors.mapping(name, Collectors.toList())));
		return ChangeView.ofMany(Action.UNDONE, names.get(Action.DELETED), names.get(Action.CREATED),
				names.get(Action.CHANGED), null, warnings);
	}

	/**
	 * @return whether the record can be read by the same ID before and after the undo
	 */
	private boolean isReadable(RecordChange change) {
		return action(change) == Action.CHANGED && change.type() != null
				&& Objects.equals(change.before().get("gramps_id"), change.after().get("gramps_id"))
				&& !this.reader.labels(change.type(), Set.of(change.handle())).isEmpty();
	}

	/**
	 * Gramps Web only checks that the records themselves are the same as after the edit. A
	 * link to a new one changes another record, and it would lead to nowhere.
	 */
	private void requireNotUsed(Edit edit) {
		Set<String> own = edit.records().stream().map(RecordChange::handle).collect(Collectors.toSet());
		Stream<Known> users = edit.records()
			.stream()
			.filter((change) -> change.isNew() && change.type() != null)
			.collect(Collectors.groupingBy(RecordChange::type,
					Collectors.mapping(RecordChange::handle, Collectors.toSet())))
			.entrySet()
			.stream()
			.flatMap((created) -> this.reader.users(created.getKey(), created.getValue()).stream())
			.filter((user) -> !own.contains(user.handle()));
		requireNone(users, edit, "Delete these links first, or use delete_records.");
		Set<String> tags = edit.records()
			.stream()
			.filter((change) -> change.isNew() && TAG.equals(change.kind()))
			.map(RecordChange::handle)
			.collect(Collectors.toSet());
		requireNone(this.reader.tagUsers(tags).stream().filter((user) -> !own.contains(user.handle())), edit,
				"Take the tag off them in Gramps Web first.");
	}

	private static void requireNone(Stream<Known> users, Edit edit, String advice) {
		List<String> names = users.map(Known::record).distinct().limit(MAX_NAMED).toList();
		if (!names.isEmpty()) {
			throw new IllegalStateException("Nothing is undone, because other records already use what edit "
					+ edit.number() + " has created: " + String.join(", ", names) + ". " + advice);
		}
	}

	/**
	 * The same the other way round: a link that comes back may lead to a record that has been
	 * deleted since.
	 */
	private void requireLinkedRecords(Edit edit) {
		RecordLinks links = new RecordLinks();
		Set<String> tags = new LinkedHashSet<>();
		for (RecordChange change : edit.records()) {
			Set<String> returningTags = tags(change.before());
			returningTags.removeAll(tags(change.after()));
			tags.addAll(returningTags);
			RecordLinks returning = new RecordLinks();
			returning.addAll(change.before());
			RecordLinks present = new RecordLinks();
			present.addAll(change.after());
			returning.removeAll(present);
			returning.handles().forEach(links::add);
		}
		List<String> own = edit.records().stream().map(RecordChange::handle).toList();
		links.removeAll(own);
		own.forEach(tags::remove);
		List<Missing> missing = Stream
			.concat(links.handles()
				.entrySet()
				.stream()
				.flatMap((linked) -> missing(RecordChange.kind(linked.getKey()), linked.getValue(),
						this.reader.labels(linked.getKey(), linked.getValue()).keySet())),
					missing(TAG, tags, this.reader.knownTags(tags)))
			.limit(MAX_NAMED)
			.toList();
		if (!missing.isEmpty()) {
			throw new IllegalStateException("Nothing is undone, because edit " + edit.number()
					+ " had links to records that are not in the tree any more: " + whatHappened(missing));
		}
	}

	/**
	 * Gramps gives the ID of a deleted record to a new one and does not mind two records with
	 * the same ID, but the tools could not tell them apart.
	 */
	private void requireFreeIds(Edit edit) {
		Set<String> own = edit.records().stream().map(RecordChange::handle).collect(Collectors.toSet());
		List<String> taken = edit.records()
			.stream()
			.filter((change) -> change.type() != null && change.before().get("gramps_id") instanceof String id
					&& !id.equals(change.after().get("gramps_id")))
			.flatMap((change) -> this.reader.withId(change.type(), change.before().get("gramps_id").toString())
				.stream())
			.filter((holder) -> !own.contains(holder.handle()))
			.map(Known::record)
			.limit(MAX_NAMED)
			.toList();
		if (!taken.isEmpty()) {
			throw new IllegalStateException("Nothing is undone, because IDs of records that would come back belong to "
					+ "others now: " + String.join(", ", taken) + ". Give those another ID in Gramps Web first.");
		}
	}

	private record Missing(String kind, String handle) {
	}

	private static Stream<Missing> missing(String kind, Set<String> handles, Set<String> present) {
		return handles.stream()
			.filter((handle) -> !present.contains(handle))
			.map((handle) -> new Missing(kind, handle));
	}

	/**
	 * The history may not know a record: it may be younger than the tree.
	 */
	private String whatHappened(List<Missing> missing) {
		List<Edit> deletions = new ArrayList<>();
		List<String> unknown = new ArrayList<>();
		for (Missing record : missing) {
			this.history.lastEdit(record.kind(), record.handle())
				.ifPresentOrElse(deletions::add, () -> unknown
					.add(new RecordChange(record.kind(), record.handle(), null, null).label()));
		}
		if (unknown.isEmpty()) {
			return named(deletions) + ". Undo the deletions first.";
		}
		String names = String.join(", ", unknown);
		return (deletions.isEmpty() ? names : named(deletions) + ", " + names)
				+ ". The history does not tell what has happened to all of them, so make the change with the editing "
				+ "tools instead.";
	}

	private static Set<String> tags(Map<String, Object> record) {
		return (record.get("tag_list") instanceof Collection<?> tags)
				? tags.stream().map(Object::toString).collect(Collectors.toCollection(LinkedHashSet::new))
				: new LinkedHashSet<>();
	}

	private List<RecordChange> undo(Edit edit) {
		return this.history.undo(edit.number())
			.orElseThrow(() -> new IllegalStateException("Nothing is undone, because the records have changed since edit "
					+ edit.number() + ": " + laterEdits(edit) + ". Undo the later edits first, or make the change with "
					+ "the editing tools."));
	}

	private String laterEdits(Edit edit) {
		return named(edit.records()
			.stream()
			.flatMap((change) -> this.history.lastEdit(change.kind(), change.handle()).stream())
			.filter((last) -> last.number() > edit.number())
			.limit(MAX_NAMED)
			.toList());
	}

	/**
	 * @param edits of one record each
	 */
	private String named(List<Edit> edits) {
		RecordTexts.Texts names = this.texts.of(edits.stream().flatMap((edit) -> edit.records().stream()).toList());
		return edits.stream()
			.map((edit) -> names.record(edit.records().getFirst()) + " in edit " + edit.number())
			.collect(Collectors.joining(", "));
	}

}

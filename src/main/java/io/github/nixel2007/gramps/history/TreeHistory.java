package io.github.nixel2007.gramps.history;

import java.util.List;
import java.util.stream.Collectors;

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
		RecordChange change = edit.records().getFirst();
		if (edit.records().size() == 1 && action(change) == Action.CHANGED && change.type() != null) {
			return this.editor.changeBy(change.type(), change.grampsId(), Action.UNDONE, () -> undo(edit));
		}
		List<RecordChange> done = RecordChange.merged(undo(edit));
		RecordTexts.Texts names = this.texts.of(done);
		return ChangeView.ofMany(Action.UNDONE, names.records(done.stream().filter(RecordChange::isGone)),
				names.records(done.stream().filter(RecordChange::isNew)),
				names.records(done.stream().filter((one) -> action(one) == Action.CHANGED)), null, null);
	}

	private List<RecordChange> undo(Edit edit) {
		return this.history.undo(edit.number())
			.orElseThrow(() -> new IllegalStateException("Nothing is undone, because the records have changed since edit "
					+ edit.number() + ": " + laterEdits(edit) + ". Undo the later edits first, or make the change with "
					+ "the editing tools."));
	}

	private String laterEdits(Edit edit) {
		List<Edit> later = edit.records()
			.stream()
			.flatMap((change) -> this.history.edits(change.kind(), change.handle(), 1, 1).edits().stream())
			.filter((last) -> last.number() > edit.number())
			.limit(MAX_NAMED)
			.toList();
		RecordTexts.Texts names = this.texts.of(later.stream().flatMap((last) -> last.records().stream()).toList());
		return later.stream()
			.map((last) -> names.record(last.records().getFirst()) + " in edit " + last.number())
			.collect(Collectors.joining(", "));
	}

}

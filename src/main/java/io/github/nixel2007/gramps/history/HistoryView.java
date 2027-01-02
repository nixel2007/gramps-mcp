package io.github.nixel2007.gramps.history;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import io.github.nixel2007.gramps.edit.ChangeView.Action;
import io.github.nixel2007.gramps.edit.ChangeView.Change;
import org.jspecify.annotations.Nullable;

/**
 * @param total how many edits there are, on all pages
 * @param edits the latest first
 */
public record HistoryView(int total, int page, List<EditView> edits) {

	/**
	 * @param number for undo_edit
	 * @param time in UTC
	 * @param what what Gramps calls the edit
	 * @param records null if there are too many of them, as after an import
	 * @param tooManyRecords how many there are, if they are not listed
	 */
	@JsonInclude(Include.NON_NULL)
	public record EditView(int number, String time, @Nullable String user, @Nullable String what,
			@Nullable List<EditedView> records, @Nullable Integer tooManyRecords) {
	}

	/**
	 * @param record as it was called after the edit, or before it if the edit has deleted it
	 */
	@JsonInclude(Include.NON_EMPTY)
	public record EditedView(String record, Action action, @Nullable List<Change> changes) {
	}

}

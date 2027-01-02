package io.github.nixel2007.gramps.history;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.nixel2007.gramps.api.GrampsEdits;
import io.github.nixel2007.gramps.api.GrampsHistory;
import io.github.nixel2007.gramps.api.GrampsHistory.Edit;
import io.github.nixel2007.gramps.api.GrampsTree;
import io.github.nixel2007.gramps.api.RecordChange;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.history.HistoryView.EditView;
import io.github.nixel2007.gramps.view.TreeReader;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class TreeHistoryTests {

	private final GrampsHistory history = mock();

	private final TreeReader reader = mock();

	private final TreeHistory treeHistory = new TreeHistory(this.history, mock(GrampsEdits.class), this.reader,
			mock(TreeEditor.class), new RecordTexts(this.reader, mock(GrampsTree.class)));

	@Test
	void importIsOnlyCounted() {
		given(this.history.edits(1, 10)).willReturn(new GrampsHistory.Page(1, List.of(edit(7, 5000, null))));

		EditView edit = this.treeHistory.read(null, 1).edits().getFirst();

		assertThat(edit.records()).isNull();
		assertThat(edit.tooManyRecords()).isEqualTo(5000);
		assertThat(edit.what()).isEqualTo("Import");
		verify(this.history, never()).edit(anyInt());
	}

	@Test
	void importIsNotUndone() {
		given(this.history.edit(7)).willReturn(Optional.of(edit(7, 5000, null)));

		assertThatIllegalArgumentException().isThrownBy(() -> this.treeHistory.undo(7)).withMessageContaining("5000");
		verify(this.history, never()).undo(anyInt());
	}

	/**
	 * Old versions of Gramps kept the records in a way that cannot be read any more.
	 */
	@Test
	void editWithoutRecordsIsNotUndone() {
		given(this.history.edit(7)).willReturn(Optional.of(edit(7, 1, List.of())));

		assertThatIllegalArgumentException().isThrownBy(() -> this.treeHistory.undo(7))
			.withMessageContaining("There is nothing to undo");
		verify(this.history, never()).undo(anyInt());
	}

	/**
	 * Tags have no ID and no tools here, but people change them in Gramps Web.
	 */
	@Test
	void editOfTagIsReadAndUndone() {
		RecordChange change = new RecordChange("Tag", "tag", Map.of("name", "To do"), Map.of("name", "Done"));
		given(this.history.edits(1, 10)).willReturn(new GrampsHistory.Page(1, List.of(edit(7, 1, null))));
		given(this.history.edit(7)).willReturn(Optional.of(edit(7, 1, List.of(change))));
		given(this.history.undo(7))
			.willReturn(Optional.of(List.of(new RecordChange("Tag", "tag", change.after(), change.before()))));

		assertThat(this.treeHistory.read(null, 1).edits().getFirst().records().getFirst().record())
			.isEqualTo("Tag Done");
		ChangeView undone = this.treeHistory.undo(7);
		assertThat(undone.alsoChanged()).containsExactly("Tag To do");
	}

	private static Edit edit(int number, int size, List<RecordChange> records) {
		return new Edit(number, Instant.EPOCH, "tester", "Import", size, records);
	}

}

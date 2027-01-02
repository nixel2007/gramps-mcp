package io.github.nixel2007.gramps.cleanup;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import io.github.nixel2007.gramps.api.GrampsEdits;
import io.github.nixel2007.gramps.api.GrampsHistory;
import io.github.nixel2007.gramps.api.GrampsTree;
import io.github.nixel2007.gramps.api.RecordChange;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.ChangeView.Action;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.history.RecordTexts;
import io.github.nixel2007.gramps.view.TreeReader;
import io.github.nixel2007.gramps.view.TreeReader.Known;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class TreeCleanerTests {

	private static final Known PERSON = new Known(RecordType.PERSON, "I0001", "person", "I0001 Lewis");

	private static final Known EVENT = new Known(RecordType.EVENT, "E0001", "event", "E0001 Birth");

	private static final RecordChange DELETED_PERSON = new RecordChange("Person", "person",
			Map.of("gramps_id", "I0001"), null);

	private final TreeReader reader = mock();

	private final TreeEditor editor = mock();

	private final GrampsEdits edits = mock();

	private final GrampsHistory history = mock();

	private final TreeCleaner cleaner = new TreeCleaner(this.reader, this.editor, this.edits, this.history,
			new RecordTexts(this.reader, mock(GrampsTree.class)));

	/**
	 * Gramps Web deletes only one kind of records at a time.
	 */
	@Test
	void whatIsAlreadyDeletedIsNamedIfTheRestFails() {
		given(this.editor.find(List.of("E0001", "I0001"))).willReturn(List.of(EVENT, PERSON));
		given(this.edits.deleteAll(RecordType.PERSON, List.of("person"))).willReturn(List.of(DELETED_PERSON,
				new RecordChange("Family", "family", Map.of("gramps_id", "F0001"), null)));
		given(this.edits.deleteAll(RecordType.EVENT, List.of("event")))
			.willThrow(new ResourceAccessException("Connection reset"));

		assertThatIllegalStateException().isThrownBy(() -> this.cleaner.delete(List.of("E0001", "I0001"), false))
			.withMessageContaining("Only a part is deleted: I0001 Lewis, family F0001.")
			.withMessageContaining("Connection reset")
			.withMessageContaining("undo_edit");
	}

	@Test
	void deletionIsReportedEvenIfNothingCanBeReadAfterIt() {
		given(this.editor.find(List.of("I0001"))).willReturn(List.of(PERSON));
		given(this.reader.attached(PERSON)).willReturn(Map.of(RecordType.NOTE, java.util.Set.of("note")));
		given(this.edits.deleteAll(RecordType.PERSON, List.of("person"))).willReturn(List.of(DELETED_PERSON));
		given(this.reader.unused(any(), any())).willThrow(new ResourceAccessException("Connection reset"));

		ChangeView deleted = this.cleaner.delete(List.of("I0001"), false);

		assertThat(deleted.action()).isEqualTo(Action.DELETED);
		assertThat(deleted.deleted()).containsExactly("I0001 Lewis");
		assertThat(deleted.warnings()).singleElement().asString().contains("do not repeat").contains("Connection reset");
	}

	/**
	 * Somebody else may merge into the same record at the same moment.
	 */
	@Test
	void mergeNamesOnlyWhatItHasDeletedItself() {
		given(this.reader.find("I0001", null)).willReturn(PERSON);
		given(this.reader.find("I0002", null))
			.willReturn(new Known(RecordType.PERSON, "I0002", "duplicate", "I0002 Lewis"));
		given(this.editor.changeBy(any(), anyString(), eq(Action.MERGED), any()))
			.willReturn(ChangeView.ofMany(Action.MERGED, null, null, null, null, null));
		given(this.history.edits("Person", "person", 1, 1)).willReturn(page(8));
		given(this.history.edits("Person", "duplicate", 1, 1)).willReturn(page(7));
		given(this.history.edit(8)).willReturn(Optional.of(merge(8, "I0003")));
		given(this.history.edit(7)).willReturn(Optional.of(merge(7, "I0002")));

		assertThat(this.cleaner.merge("I0001", "I0002").deleted()).containsExactly("I0002 Lewis");
	}

	/**
	 * Gramps Web tells the history of a very big merge without the records.
	 */
	@Test
	void mergeTellsThatItMayHaveDeletedMore() {
		given(this.reader.find("I0001", null)).willReturn(PERSON);
		given(this.reader.find("I0002", null))
			.willReturn(new Known(RecordType.PERSON, "I0002", "duplicate", "I0002 Lewis"));
		given(this.editor.changeBy(any(), anyString(), eq(Action.MERGED), any()))
			.willReturn(ChangeView.ofMany(Action.MERGED, null, null, null, null, List.of("Another warning")));
		given(this.history.edits("Person", "duplicate", 1, 1)).willReturn(page(7));
		given(this.history.edit(7)).willReturn(
				Optional.of(new GrampsHistory.Edit(7, Instant.EPOCH, "tester", "Merge Person", 300, null)))
			.willThrow(new ResourceAccessException("Connection reset"));

		for (int i = 0; i < 2; i++) {
			ChangeView merged = this.cleaner.merge("I0001", "I0002");

			assertThat(merged.deleted()).containsExactly("I0002 Lewis");
			assertThat(merged.warnings()).hasSize(2).contains("Another warning").last().asString()
				.contains("may have been deleted");
		}
	}

	private static GrampsHistory.Page page(int number) {
		return new GrampsHistory.Page(1, List.of(merge(number, null)));
	}

	private static GrampsHistory.Edit merge(int number, String deleted) {
		return new GrampsHistory.Edit(number, Instant.EPOCH, "tester", "Merge Person", 1,
				(deleted != null) ? List.of(new RecordChange("Person", deleted,
						Map.of("gramps_id", deleted, "primary_name",
								Map.of("_class", "Name", "first_name", "Lewis", "surname_list", List.of())),
						null)) : List.of());
	}

	@Test
	void longListOfUsersIsCut() {
		Known place = new Known(RecordType.PLACE, "P0001", "place", "P0001 Village");
		given(this.editor.find(List.of("P0001"))).willReturn(List.of(place));
		given(this.reader.users(place)).willReturn(IntStream.range(0, 12)
			.mapToObj((i) -> new Known(RecordType.EVENT, "E" + i, "event" + i, "E" + i + " Birth"))
			.toList());

		assertThatIllegalArgumentException().isThrownBy(() -> this.cleaner.delete(List.of("P0001"), false))
			.withMessageContaining("E9 Birth and 2 more")
			.withMessageContaining("evenIfUsed");
		verify(this.edits, never()).deleteAll(any(), any());
	}

	@Test
	void accountWithoutTheRightDeletesNothing() {
		given(this.editor.find(List.of("E0001"))).willReturn(List.of(EVENT));
		willThrow(new IllegalStateException("only add")).given(this.edits).requireEditor();

		assertThatIllegalStateException().isThrownBy(() -> this.cleaner.delete(List.of("E0001"), true));
		verify(this.edits, never()).deleteAll(any(), any());
	}

}

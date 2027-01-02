package io.github.nixel2007.gramps.cleanup;

import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.nixel2007.gramps.api.GrampsEdits;
import io.github.nixel2007.gramps.api.GrampsHistory;
import io.github.nixel2007.gramps.api.RecordChange;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.history.RecordTexts;
import io.github.nixel2007.gramps.view.TreeReader;
import io.github.nixel2007.gramps.view.TreeReader.Known;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class TreeCleanerTests {

	private final TreeReader reader = mock();

	private final TreeEditor editor = mock();

	private final GrampsEdits edits = mock();

	private final TreeCleaner cleaner = new TreeCleaner(this.reader, this.editor, this.edits, mock(GrampsHistory.class),
			mock(RecordTexts.class));

	/**
	 * Gramps Web deletes only one kind of records at a time.
	 */
	@Test
	void whatIsAlreadyDeletedIsNamedIfTheRestFails() {
		List<String> records = List.of("E0001", "I0001");
		given(this.editor.find(records)).willReturn(List.of(new Known(RecordType.EVENT, "E0001", "event", "E0001 Birth"),
				new Known(RecordType.PERSON, "I0001", "person", "I0001 Lewis")));
		given(this.edits.deleteAll(RecordType.PERSON, List.of("person")))
			.willReturn(List.of(new RecordChange("Person", "person", Map.of("gramps_id", "I0001"), null)));
		given(this.edits.deleteAll(RecordType.EVENT, List.of("event")))
			.willThrow(new ResourceAccessException("Connection reset"));

		assertThatIllegalStateException().isThrownBy(() -> this.cleaner.delete(records, false))
			.withMessageContaining("Only a part is deleted: I0001 Lewis.")
			.withMessageContaining("Connection reset")
			.withMessageContaining("undo_edit");
	}

	@Test
	void longListOfUsersIsCut() {
		Known place = new Known(RecordType.PLACE, "P0001", "place", "P0001 Village");
		given(this.editor.find(List.of("P0001"))).willReturn(List.of(place));
		given(this.reader.users(place)).willReturn(java.util.stream.IntStream.range(0, 12)
			.mapToObj((i) -> new Known(RecordType.EVENT, "E" + i, "event" + i, "E" + i + " Birth"))
			.toList());

		assertThatIllegalArgumentException().isThrownBy(() -> this.cleaner.delete(List.of("P0001"), false))
			.withMessageContaining("E9 Birth and 2 more")
			.withMessageContaining("evenIfUsed");
		verify(this.edits, never()).deleteAll(any(), any());
	}

	@Test
	void accountWithoutTheRightDeletesNothing() {
		given(this.editor.find(List.of("E0001")))
			.willReturn(List.of(new Known(RecordType.EVENT, "E0001", "event", "E0001 Birth")));
		given(this.reader.unused(eq(RecordType.EVENT), eq(Set.of()))).willReturn(List.of());
		willThrow(new IllegalStateException("only add")).given(this.edits).requireEditor();

		assertThatIllegalStateException().isThrownBy(() -> this.cleaner.delete(List.of("E0001"), true));
		verify(this.edits, never()).deleteAll(any(), any());
	}

}

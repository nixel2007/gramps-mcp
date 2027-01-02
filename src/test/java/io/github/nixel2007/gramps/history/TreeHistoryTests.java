package io.github.nixel2007.gramps.history;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.github.nixel2007.gramps.api.GrampsEdits;
import io.github.nixel2007.gramps.api.GrampsHistory;
import io.github.nixel2007.gramps.api.GrampsHistory.Edit;
import io.github.nixel2007.gramps.api.GrampsTree;
import io.github.nixel2007.gramps.api.RecordChange;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.history.HistoryView.EditView;
import io.github.nixel2007.gramps.history.HistoryView.EditedView;
import io.github.nixel2007.gramps.view.TreeReader;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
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

	/**
	 * After the undo the record cannot be read by the ID that it had before.
	 */
	@Test
	void changeOfIdIsUndone() {
		RecordChange change = new RecordChange("Source", "source", Map.of("gramps_id", "S0001", "title", "Book"),
				Map.of("gramps_id", "S0002", "title", "Book"));
		given(this.history.edit(7)).willReturn(Optional.of(edit(7, 1, List.of(change))));
		given(this.reader.labels(RecordType.SOURCE, Set.of("source"))).willReturn(Map.of("source", "S0002 Book"));
		given(this.history.undo(7))
			.willReturn(Optional.of(List.of(new RecordChange("Source", "source", change.after(), change.before()))));

		ChangeView undone = this.treeHistory.undo(7);

		assertThat(undone).isNotNull();
		assertThat(undone.alsoChanged()).containsExactly("S0001 Book");
	}

	/**
	 * Families are linked not only as families of parents or of children, but also in the
	 * ordinances of the Latter-day Saints.
	 */
	@Test
	void ordinanceDoesNotComeBackWithoutItsFamily() {
		RecordChange change = new RecordChange("Person", "person",
				Map.of("gramps_id", "I0001", "lds_ord_list", List.of(Map.of("_class", "LdsOrd", "famc", "family"))),
				Map.of("gramps_id", "I0001", "lds_ord_list", List.of()));
		RecordChange deletion = new RecordChange("Family", "family", Map.of("gramps_id", "F0001"), null);
		given(this.history.edit(7)).willReturn(Optional.of(edit(7, 1, List.of(change))));
		given(this.history.lastEdit("Family", "family")).willReturn(Optional.of(edit(9, 1, List.of(deletion))));

		assertThatIllegalStateException().isThrownBy(() -> this.treeHistory.undo(7))
			.withMessageContaining("F0001 in edit 9");
		verify(this.history, never()).undo(anyInt());
	}

	/**
	 * The history may be younger than the tree or may have been cleared.
	 */
	@Test
	void linkToRecordThatNobodyKnowsDoesNotComeBack() {
		RecordChange change = new RecordChange("Person", "person",
				Map.of("gramps_id", "I0001", "note_list", List.of("note"), "tag_list", List.of("tag")),
				Map.of("gramps_id", "I0001", "note_list", List.of(), "tag_list", List.of()));
		given(this.history.edit(7)).willReturn(Optional.of(edit(7, 1, List.of(change))));
		given(this.history.lastEdit("Note", "note")).willReturn(Optional.empty());
		given(this.history.lastEdit("Tag", "tag")).willReturn(Optional.empty());

		assertThatIllegalStateException().isThrownBy(() -> this.treeHistory.undo(7))
			.withMessageContaining("Nothing is undone")
			.withMessageContaining("note note, tag tag")
			.withMessageNotContaining("Undo the deletions");
		verify(this.history, never()).undo(anyInt());
	}

	/**
	 * The text of a note may have links to records, which Gramps counts like any others.
	 */
	@Test
	void linkInTextDoesNotComeBackWithoutItsRecord() {
		RecordChange change = new RecordChange("Note", "note",
				Map.of("gramps_id", "N0001", "text",
						Map.of("_class", "StyledText", "string", "gramps://Person/handle/plain-text", "tags",
								List.of(Map.of("_class", "StyledTextTag", "value", "gramps://Person/handle/person-1"),
										Map.of("_class", "StyledTextTag", "value", "https://example.org/handle/1")))),
				Map.of("gramps_id", "N0001", "text", Map.of("_class", "StyledText", "string", "Lewis")));
		RecordChange deletion = new RecordChange("Person", "person-1", Map.of("gramps_id", "I0001"), null);
		given(this.history.edit(7)).willReturn(Optional.of(edit(7, 1, List.of(change))));
		given(this.history.lastEdit("Person", "person-1")).willReturn(Optional.of(edit(9, 1, List.of(deletion))));

		assertThatIllegalStateException().isThrownBy(() -> this.treeHistory.undo(7))
			.withMessageContaining("I0001 in edit 9")
			.withMessageNotContaining("plain");
		verify(this.history, never()).undo(anyInt());
	}

	@Test
	void undoIsReportedEvenIfNothingCanBeReadAfterIt() {
		RecordChange change = new RecordChange("Family", "family", null,
				Map.of("gramps_id", "F0001", "father_handle", "father"));
		given(this.history.edit(7)).willReturn(Optional.of(edit(7, 1, List.of(change))));
		given(this.history.undo(7))
			.willReturn(Optional.of(List.of(new RecordChange("Family", "family", change.after(), null))));
		given(this.reader.labels(RecordType.PERSON, Set.of("father")))
			.willThrow(new ResourceAccessException("Connection reset"));

		ChangeView undone = this.treeHistory.undo(7);

		assertThat(undone.action()).isEqualTo(ChangeView.Action.UNDONE);
		assertThat(undone.deleted()).containsExactly("family F0001");
		assertThat(undone.warnings()).singleElement().asString().contains("do not repeat").contains("Connection reset");
	}

	/**
	 * The name goes into other tools, which compare it with the name in the tree by words.
	 */
	@Test
	void onlyNotesAreCut() {
		String title = "Parish register ".repeat(6) + "Saratov";
		given(this.history.edits(1, 10)).willReturn(new GrampsHistory.Page(1, List.of(edit(7, 2, null))));
		given(this.history.edit(7)).willReturn(Optional.of(edit(7, 2,
				List.of(new RecordChange("Source", "source", null, Map.of("gramps_id", "S0001", "title", title)),
						new RecordChange("Note", "note", null, Map.of("gramps_id", "N0001", "text", title))))));

		assertThat(this.treeHistory.read(null, 1).edits().getFirst().records()).extracting(EditedView::record)
			.satisfiesExactly((source) -> assertThat(source).isEqualTo("S0001 " + title),
					(note) -> assertThat(note).startsWith("N0001 Parish").endsWith("…"));
	}

	@Test
	void familyAndPlaceOfOrdinanceAreNamed() {
		RecordChange change = new RecordChange("Person", "person", ordinance("family1", "place"),
				ordinance("family2", "place"));
		given(this.history.edits(1, 10)).willReturn(new GrampsHistory.Page(1, List.of(edit(7, 1, null))));
		given(this.history.edit(7)).willReturn(Optional.of(edit(7, 1, List.of(change))));
		given(this.reader.labels(RecordType.FAMILY, Set.of("family1", "family2")))
			.willReturn(Map.of("family1", "F0001 Lewis", "family2", "F0002 Lewis"));
		given(this.reader.labels(RecordType.PLACE, Set.of("place"))).willReturn(Map.of("place", "P0001 Village"));

		assertThat(this.treeHistory.read(null, 1).edits().getFirst().records().getFirst().changes())
			.containsExactly(new ChangeView.Change("ordinances", "Logan, P0001 Village, F0001 Lewis",
					"Logan, P0001 Village, F0002 Lewis"));
	}

	/**
	 * Names, attributes and links to events have sources and notes of their own.
	 */
	@Test
	void sourcesAndNotesOfPartsAreNamed() {
		given(this.reader.labels(RecordType.CITATION, Set.of("old", "new")))
			.willReturn(Map.of("old", "C0001 Census", "new", "C0002 Register"));
		given(this.reader.labels(RecordType.NOTE, Set.of("note"))).willReturn(Map.of("note", "N0001 Witness"));
		given(this.reader.labels(RecordType.EVENT, Set.of("event"))).willReturn(Map.of("event", "E0001 Birth"));

		assertThat(changes(
				Map.of("primary_name", name("old"), "event_ref_list", List.of(Map.of("ref", "event", "note_list", List.of()))),
				Map.of("primary_name", name("new"), "event_ref_list",
						List.of(Map.of("ref", "event", "note_list", List.of("note"))))))
			.containsExactlyInAnyOrder(new ChangeView.Change("name: sources", "C0001 Census", "C0002 Register"),
					new ChangeView.Change("events: notes", null, "N0001 Witness"));
	}

	private static Map<String, Object> name(String citation) {
		return Map.of("_class", "Name", "first_name", "Lewis", "surname_list", List.of(), "citation_list",
				List.of(citation));
	}

	/**
	 * Otherwise the edit would seem to have changed nothing.
	 */
	@Test
	void changeThatCannotBeShownIsMentioned() {
		given(this.reader.labels(RecordType.MEDIA, Set.of("photo"))).willReturn(Map.of("photo", "O0001 Photo"));

		assertThat(changes(Map.of("media_list", List.of(Map.of("ref", "photo", "rect", List.of(0, 0, 50, 50)))),
				Map.of("media_list", List.of(Map.of("ref", "photo", "rect", List.of(0, 0, 90, 90))))))
			.containsExactly(new ChangeView.Change("media", null, "details that are not shown here"));
		assertThat(changes(Map.of("tag_list", List.of()), Map.of("tag_list", List.of("tag"))))
			.containsExactly(new ChangeView.Change("tags", null, "details that are not shown here"));
	}

	private List<ChangeView.Change> changes(Map<String, Object> before, Map<String, Object> after) {
		given(this.history.edits(1, 10)).willReturn(new GrampsHistory.Page(1, List.of(edit(7, 1, null))));
		given(this.history.edit(7))
			.willReturn(Optional.of(edit(7, 1, List.of(new RecordChange("Person", "person", before, after)))));
		return this.treeHistory.read(null, 1).edits().getFirst().records().getFirst().changes();
	}

	private static Map<String, Object> ordinance(String family, String place) {
		return Map.of("gramps_id", "I0001", "lds_ord_list",
				List.of(Map.of("_class", "LdsOrd", "temple", "Logan", "famc", family, "place", place)));
	}

	private static Edit edit(int number, int size, List<RecordChange> records) {
		return new Edit(number, Instant.EPOCH, "tester", "Import", size, records);
	}

}

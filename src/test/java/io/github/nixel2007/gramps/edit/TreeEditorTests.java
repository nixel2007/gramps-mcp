package io.github.nixel2007.gramps.edit;

import java.util.List;

import io.github.nixel2007.gramps.api.Draft;
import io.github.nixel2007.gramps.api.GrampsEdits;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.config.AppProperties;
import io.github.nixel2007.gramps.view.TreeReader;
import io.github.nixel2007.gramps.view.TreeReader.Known;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class TreeEditorTests {

	private final GrampsEdits edits = mock();

	private final TreeReader reader = mock();

	private final TreeEditor editor = new TreeEditor(this.reader, this.edits,
			new Changes(JsonMapper.shared()),
			new AppProperties("http://localhost", "http://gramps", "secret-1234567890-1234567890", "data"));

	/**
	 * Gramps Web cannot create records and change others in one transaction.
	 */
	@Test
	void newRecordsAreDeletedIfTheyCannotBeLinked() {
		Draft.Event birth = TreeEditor.draft(RecordType.EVENT, new Draft.Event());
		Draft.Person person = TreeEditor.draft(RecordType.PERSON, new Draft.Person());
		Known family = new Known(RecordType.FAMILY, "F0001", "family-handle", "F0001 Lewis");
		willThrow(new IllegalStateException("Somebody has changed F0001")).given(this.edits)
			.change(eq(RecordType.FAMILY), eq("family-handle"), any());

		assertThatIllegalStateException()
			.isThrownBy(() -> this.editor.create(RecordType.PERSON, List.of(birth, person), null, List.of(family),
					(draft, handle) -> {
					}))
			.withMessageContaining("F0001");

		InOrder order = inOrder(this.edits);
		order.verify(this.edits).delete(RecordType.PERSON, person.handle);
		order.verify(this.edits).delete(RecordType.EVENT, birth.handle);
	}

	/**
	 * Otherwise a contributor, who may only add records, would leave them unlinked.
	 */
	@Test
	void nothingIsCreatedIfTheAccountMayNotLinkIt() {
		Draft.Note note = TreeEditor.draft(RecordType.NOTE, new Draft.Note());
		Known person = new Known(RecordType.PERSON, "I0001", "person-handle", "I0001 Lewis");
		willThrow(new IllegalStateException("only add")).given(this.edits).requireEditor();

		assertThatIllegalStateException().isThrownBy(
				() -> this.editor.create(RecordType.NOTE, List.of(note), null, List.of(person), (draft, handle) -> {
				}));
		assertThatIllegalStateException()
			.isThrownBy(() -> this.editor.changeWith(person, List.of(note), null, (draft) -> {
			}));
		assertThatIllegalStateException().isThrownBy(() -> this.editor.createMedia(MediaType.IMAGE_PNG,
				new ByteArrayResource(new byte[1]), "Scan", null, List.of()));

		verify(this.edits, never()).create(any());
		verify(this.edits, never()).upload(any(), any());
	}

	/**
	 * Otherwise the agent would repeat an edit that is already made.
	 */
	@Test
	void savedRecordIsReportedEvenIfItCannotBeRead() {
		given(this.edits.upload(any(), any())).willReturn(new GrampsEdits.Uploaded("handle", "O0001"));
		given(this.reader.view(any(), any())).willThrow(new ResourceAccessException("timeout"));
		given(this.reader.find(any(), any())).willThrow(new ResourceAccessException("timeout"));

		ChangeView saved = this.editor.createMedia(MediaType.IMAGE_PNG, new ByteArrayResource(new byte[1]), "Scan",
				null, List.of());

		assertThat(saved.record()).isEqualTo("O0001");
		assertThat(saved.action()).isEqualTo(ChangeView.Action.CREATED);
		assertThat(saved.warnings()).singleElement().asString().contains("is saved").contains("timeout");
		verify(this.edits, never()).delete(any(), any());
	}

	@Test
	void onlyTheChangedPartOfLongTextIsShown() {
		String start = "Одинаковое начало. ".repeat(50);
		Changes changes = new Changes(JsonMapper.shared());

		List<ChangeView.Change> shown = changes.between(new Text(start + "было"), new Text(start + "стало"));

		assertThat(shown).singleElement().satisfies((change) -> {
			assertThat(change.before()).startsWith("…").endsWith("было").hasSizeLessThan(80);
			assertThat(change.after()).startsWith("…").endsWith("стало").hasSizeLessThan(80);
		});
	}

	record Text(String text) {
	}

}

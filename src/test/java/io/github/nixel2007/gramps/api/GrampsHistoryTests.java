package io.github.nixel2007.gramps.api;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.account.CurrentAccount;
import io.github.nixel2007.gramps.api.GrampsHistoryApi.Change;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class GrampsHistoryTests {

	private final GrampsHistoryApi api = mock();

	private final CurrentAccount account = mock();

	private final GrampsHistory history = new GrampsHistory(this.api, this.account);

	@BeforeEach
	void askAsSomebody() {
		given(this.account.ask(any()))
			.willAnswer((call) -> call.<Function<String, ?>>getArgument(0).apply("token"));
	}

	/**
	 * Saves without a transaction stay on the pages of Gramps Web, though they belong to no
	 * edit.
	 */
	@ParameterizedTest
	@CsvSource({ "1, 9 8", "2, 7 5", "3, 4", "4, ''" })
	void pagesAreMadeOfEditsAndNotOfSaves(int page, String numbers) {
		saved(9, 8, 8, 8, null, 7, null, 5, 5, 4);

		GrampsHistory.Page found = this.history.edits("Note", "note", page, 2);

		assertThat(found.total()).isEqualTo(5);
		assertThat(found.edits()).extracting((edit) -> String.valueOf(edit.number()))
			.containsExactlyElementsOf(Stream.of(numbers.split(" ")).filter((number) -> !number.isEmpty()).toList());
	}

	@Test
	void savesOfOneEditAreTakenTogether() {
		saved(8, 8, 8, 7);

		GrampsHistory.Edit edit = this.history.edits("Note", "note", 1, 1).edits().getFirst();

		assertThat(edit.size()).isEqualTo(3);
		assertThat(edit.records()).singleElement().satisfies((record) -> {
			assertThat(record.before()).containsEntry("text", 1);
			assertThat(record.after()).containsEntry("text", 4);
		});
	}

	/**
	 * Somebody edits the record while its history is being read.
	 */
	@Test
	void editMadeMeanwhileDoesNotSpoilThePage() {
		saved(3, 2, 2, 1);
		List<Change> before = this.api.changesOf("token", "Note", "note", 1, 100, false, false);
		List<Change> after = Stream.concat(Stream.of(save(4, 5)), before.stream()).toList();
		given(this.api.changesOf(any(), eq("Note"), eq("note"), anyInt(), anyInt(), anyBoolean(), anyBoolean()))
			.willReturn(before)
			.willAnswer((call) -> page(after, call.getArgument(3), call.getArgument(4)));

		List<GrampsHistory.Edit> edits = this.history.edits("Note", "note", 1, 2).edits();

		assertThat(edits).extracting(GrampsHistory.Edit::number).containsExactly(4, 3);
	}

	@Test
	void lastEditIsFoundBehindSavesWithoutOne() {
		saved(null, null, 7, 6);

		assertThat(this.history.lastEdit("Note", "note").orElseThrow().number()).isEqualTo(7);
	}

	@Test
	void recordWithoutHistoryHasNoLastEdit() {
		saved();

		assertThat(this.history.lastEdit("Note", "note")).isEmpty();
	}

	/**
	 * @param transactions of every save, the latest first
	 */
	private void saved(Integer... transactions) {
		List<Change> changes = IntStream.range(0, transactions.length)
			.mapToObj((i) -> save(transactions[i], transactions.length - i))
			.toList();
		given(this.api.changesOf(any(), eq("Note"), eq("note"), anyInt(), anyInt(), anyBoolean(), anyBoolean()))
			.willAnswer((call) -> page(changes, call.getArgument(3), call.getArgument(4)));
	}

	private static Change save(Integer transaction, int version) {
		return new Change("Note", "note", 1, Map.of("text", version - 1), Map.of("text", version), transaction, null,
				0);
	}

	private static List<Change> page(List<Change> changes, int page, int size) {
		return changes.stream().skip((page - 1L) * size).limit(size).toList();
	}

}

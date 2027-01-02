package io.github.nixel2007.gramps.api;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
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

	@Test
	void recordWithoutHistoryHasNoLastEdit() {
		saved();

		assertThat(this.history.lastEdit("Note", "note")).isEmpty();
	}

	/**
	 * @param transactions of every save, the latest first
	 */
	private void saved(Integer... transactions) {
		given(this.api.changesOf(any(), eq("Note"), eq("note"), anyInt(), anyInt(), anyBoolean(), anyBoolean()))
			.willAnswer((call) -> {
				int page = call.getArgument(3);
				int size = call.getArgument(4);
				List<Change> changes = new java.util.ArrayList<>();
				for (int i = 0; i < transactions.length; i++) {
					int version = transactions.length - i;
					changes.add(new Change("Note", "note", 1, Map.of("text", version - 1), Map.of("text", version),
							transactions[i], null, 0));
				}
				return changes.stream().skip((page - 1L) * size).limit(size).toList();
			});
	}

}

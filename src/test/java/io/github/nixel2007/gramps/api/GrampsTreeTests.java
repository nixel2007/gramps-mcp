package io.github.nixel2007.gramps.api;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.account.CurrentAccount;
import org.junit.jupiter.api.Test;

import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class GrampsTreeTests {

	private final GrampsApi api = mock();

	private final CurrentAccount account = mock();

	private final GrampsTree tree = new GrampsTree(this.api, this.account);

	/**
	 * A person added meanwhile moves the last one of a page to the next page.
	 */
	@Test
	void everybodyIsReadOnce() {
		given(this.account.ask(any()))
			.willAnswer((call) -> call.<Function<String, ?>>getArgument(0).apply("token"));
		ResponseEntity<List<Gramps.Entry>> firstPage = page("first", "second");
		ResponseEntity<List<Gramps.Entry>> secondPage = page("second", "third");
		given(this.api.people("token", 1, 1000)).willReturn(firstPage);
		given(this.api.people("token", 2, 1000)).willReturn(secondPage);

		assertThat(this.tree.people()).extracting(Gramps.Entry::handle).containsExactly("first", "second", "third");
	}

	private static ResponseEntity<List<Gramps.Entry>> page(String... handles) {
		return ResponseEntity.ok().header("X-Total-Count", "1003").body(Stream.of(handles).map((handle) -> {
			Gramps.Entry person = mock();
			given(person.handle()).willReturn(handle);
			return person;
		}).toList());
	}

}

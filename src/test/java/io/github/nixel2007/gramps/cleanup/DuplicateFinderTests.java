package io.github.nixel2007.gramps.cleanup;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.Gramps;
import io.github.nixel2007.gramps.view.PersonView.Relative;
import io.github.nixel2007.gramps.view.TreeReader;
import io.github.nixel2007.gramps.view.TreeReader.Namesake;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class DuplicateFinderTests {

	private final TreeReader reader = mock();

	private final DuplicateFinder finder = new DuplicateFinder(this.reader);

	/**
	 * Millions of pairs do not fit into the memory, and only one page of them is needed.
	 */
	@Test
	void manyNamesakesAreCountedButNotKept() {
		int people = 3000;
		given(this.reader.everybody()).willReturn(
				IntStream.range(0, people).mapToObj((i) -> person("I" + i, "1850", name("Lewis"))).toList());

		DuplicatesView first = this.finder.find(null, 1);
		DuplicatesView second = this.finder.find(null, 2);

		assertThat(first.total()).isEqualTo(people * (people - 1) / 2);
		assertThat(first.pairs()).hasSize(20).doesNotHaveDuplicates().doesNotContainAnyElementsOf(second.pairs());
		assertThat(second.pairs()).hasSize(20);
	}

	/**
	 * To find a page, all the pairs before it are kept.
	 */
	@Test
	void farPagesAreRefusedBeforeReading() {
		assertThatIllegalArgumentException().isThrownBy(() -> this.finder.find(null, 501))
			.withMessageContaining("500");
		verify(this.reader, never()).everybody();
		assertThat(this.finder.find(null, 500).pairs()).isEmpty();
	}

	@Test
	void mostLikelyPairsComeFirst() {
		given(this.reader.everybody()).willReturn(List.of(person("I1", "1850", name("Lewis")),
				person("I2", "1854", name("Lewis")), person("I3", "1850", name("Lewis"))));

		DuplicatesView found = this.finder.find(null, 1);

		assertThat(found.total()).isEqualTo(3);
		assertThat(found.pairs().getFirst().first().person()).isEqualTo("I1");
		assertThat(found.pairs().getFirst().second().person()).isEqualTo("I3");
		assertThat(this.finder.find(null, 2).pairs()).isEmpty();
	}

	@Test
	void pairWithTwoCommonNamesIsFoundOnce() {
		given(this.reader.everybody()).willReturn(List.of(person("I1", "1850", name("Lewis"), name("Louis")),
				person("I2", "1850", name("Louis"), name("Lewis"))));

		assertThat(this.finder.find(null, 1).total()).isEqualTo(1);
		assertThat(this.finder.find(null, 1).pairs()).hasSize(1);
	}

	private static Gramps.Name name(String givenName) {
		return new Gramps.Name(null, givenName, List.of(new Gramps.Surname(null, "Garner")), null);
	}

	private static Namesake person(String id, String birth, Gramps.Name... names) {
		return new Namesake(new Relative(id, birth, null), "male", Stream.of(names).toList(), birth, null, List.of());
	}

}

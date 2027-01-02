package io.github.nixel2007.gramps.cleanup;

import java.util.List;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.Gramps;
import io.github.nixel2007.gramps.view.PersonView.Relative;
import io.github.nixel2007.gramps.view.TreeReader.Namesake;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class LikenessTests {

	@ParameterizedTest
	@CsvSource({ "Егор Иванович|Смирнов, Егор Иванович|Смирнов", "Егор|Смирнов, Егор Иванович|Смирнов",
			"Фёдор|Ванькин, Федор|Ванкин", "Иван Петрович|Смирнов, Иван Петров|Смирнов",
			"Anna|Kowalski, Anna|Kowalska", "Анна|Достоевский, Анна|Достоевская", "JOHN|Smith, John|smith",
			"Матрёна Яковлевна|, Матрена Яковлевна|Смирнова" })
	void namesMayDifferInSpelling(String first, String second) {
		assertThat(compare(person(first, "1850", null), person(second, "1850", null))).isTrue();
	}

	@ParameterizedTest
	@CsvSource({ "Егор|Смирнов, Иван|Смирнов", "Егор|Смирнов, Егор|Кузнецов", "Иван Петрович|Смирнов, Иван Фёдорович|Смирнов",
			"Иван Фёдорович|Смирнов, Иван Федотович|Смирнов", "Матрёна|, Матрёна|Смирнова", "|Смирнов, |Смирнов",
			"Ян|Ким, Ян|Кин" })
	void differentNamesAreDifferentPeople(String first, String second) {
		assertThat(compare(person(first, "1850", null), person(second, "1850", null))).isFalse();
	}

	@ParameterizedTest
	@CsvSource(nullValues = "-", value = { "1850, -, 1855, -, true", "1850, -, 1856, -, false",
			"about 1733, -, 1735-02-01, -, true", "between 1840 and 1850, -, 1845, -, true",
			"1850, 1900, 1850, 1920, false", "-, 1801, 1802, -, false", "-, 1801, -, 1801, true",
			"before 1800, -, 1750, -, false", "-, -, -, -, false", "1699/700-01-12, -, 1650, -, false",
			"1700-01-12, -, 1700, 1699/700-02-12, true", "1721/2-01-12, -, 1727, -, true",
			"99-01-12, -, 100, -, true", "between 95 and 99, -, 7, -, false", "99 (Julian), -, 99, -, true",
			"12 May 1733, -, 1733, -, true", "12 May 1733, -, 12-01-01, -, false",
			"'May 12, 1733', -, 1733, -, true", "1733 (Mar25), -, 25, -, false",
			"May 12 1733, -, 1700, -, false", "May 12 1733, -, 1733, -, true",
			"May 12, -, 12, -, false", "12 мая, -, 12, -, false", "12.05, -, 5, -, false", "about 99, -, 99, -, true",
			"from 95 to 99, -, 97, -, true" })
	void datesDecide(String birth, String death, String otherBirth, String otherDeath, boolean alike) {
		assertThat(compare(person("Егор|Смирнов", birth, death), person("Егор|Смирнов", otherBirth, otherDeath)))
			.isEqualTo(alike);
	}

	@Test
	void sexMayOnlyBeUnknown() {
		Namesake man = person("Женя|Смирнов", "1850", null);

		assertThat(compare(man, with(man, "female", man.names(), List.of()))).isFalse();
		assertThat(compare(man, with(man, "unknown", man.names(), List.of()))).isTrue();
	}

	@Test
	void otherNamesCountToo() {
		Namesake wife = person("Анна|Смирнова", "1850", null);
		Namesake girl = person("Анна|Кузнецова", "1850", null);

		assertThat(compare(girl, with(wife, "male", Stream.concat(wife.names().stream(), girl.names().stream()).toList(),
				List.of())))
			.isTrue();
	}

	@Test
	void sameParentsAreEnoughWithoutDates() {
		Namesake child = person("Егор|Смирнов", null, null);

		assertThat(compare(with(child, "male", child.names(), List.of("f1")),
				with(child, "male", child.names(), List.of("f2", "f1"))))
			.isTrue();
	}

	@Test
	void namesAloneAreEnoughOnlyIfAskedFor() {
		Likeness.Person person = new Likeness.Person(person("Егор|Смирнов", null, null));

		assertThat(Likeness.of(person, person, false)).isEmpty();
		assertThat(Likeness.of(person, person, true)).isPresent();
	}

	@Test
	void sameDatesAndPatronymicMakeItMoreLikely() {
		Likeness.Person person = new Likeness.Person(person("Егор Иванович|Смирнов", "1850", "1900"));
		Likeness.Person less = new Likeness.Person(person("Егор|Смирнов", "1854", null));

		assertThat(Likeness.of(person, person, false).orElseThrow().score())
			.isGreaterThan(Likeness.of(person, less, false).orElseThrow().score());
		assertThat(Likeness.of(person, less, false).orElseThrow().reasons()).containsExactly("the same name",
				"born at most 4 years apart");
	}

	/**
	 * A year that is not exact can only agree with another one.
	 */
	@ParameterizedTest
	@CsvSource({ "1850-02-01, 1850, born in the same year", "1721/2-01-12, 1722, born in the same year",
			"between 1840 and 1850, 1845, the dates of birth agree",
			"between 1840 and 1850, 1852, the dates of birth almost agree",
			"about 1850, 1850, the dates of birth agree", "12 May 1733, 1733, born in the same year" })
	void reasonPromisesNoMoreThanTheDatesDo(String birth, String otherBirth, String reason) {
		assertThat(Likeness
			.of(new Likeness.Person(person("Егор|Смирнов", birth, null)),
					new Likeness.Person(person("Егор|Смирнов", otherBirth, null)), false)
			.orElseThrow()
			.reasons()).containsExactly("the same name", reason);
	}

	private static boolean compare(Namesake first, Namesake second) {
		return Likeness.of(new Likeness.Person(first), new Likeness.Person(second), false).isPresent();
	}

	private static Namesake with(Namesake person, String sex, List<Gramps.Name> names, List<String> parents) {
		return new Namesake(person.person(), sex, names, person.birth(), person.death(), parents);
	}

	/**
	 * @param name the given name and the surname with | between them
	 */
	private static Namesake person(String name, String birth, String death) {
		String[] parts = name.split("\\|", -1);
		return new Namesake(new Relative("I0001", birth, death), "male",
				List.of(new Gramps.Name(null, parts[0], List.of(new Gramps.Surname(null, parts[1])), null)), birth,
				death, List.of());
	}

}

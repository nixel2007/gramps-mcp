package io.github.nixel2007.gramps.edit;

import java.util.List;
import java.util.Map;

import io.github.nixel2007.gramps.api.Draft;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class DateTextTests {

	@ParameterizedTest
	@ValueSource(strings = { "1769-03-18", "1769-03", "1769", "about 1733", "before 1800", "after 1800",
			"between 1782 and 1816", "from 1782 to 1790-05", "from 1782", "to 1790", "estimated about 1733 (Julian)",
			"calculated 1700-02-29 (Julian)" })
	void storedDateIsWrittenAsItWasGiven(String text) {
		assertThat(DateText.text(stored(DateText.parse(text)))).isEqualTo(text);
	}

	@Test
	void dateThatIsNotThereHasNoText() {
		assertThat(DateText.text(stored(DateText.parse("")))).isNull();
	}

	@Test
	void dayWithoutMonthIsNotTakenForMonth() {
		assertThat(DateText.text(Map.of("dateval", List.of(12, 0, 1900, false)))).isEqualTo("1900-00-12");
	}

	/**
	 * Where the year began in March, January and February are written with both years.
	 */
	@ParameterizedTest
	@CsvSource({ "1722, 1721/2-01-12", "1730, 1729/30-01-12", "1700, 1699/700-01-12" })
	void doubleYearIsWrittenAsGrampsDoes(int year, String text) {
		assertThat(DateText.text(Map.of("dateval", List.of(12, 1, year, true)))).isEqualTo(text);
	}

	@Test
	void dateInWordsStaysInWords() {
		assertThat(DateText.text(Map.of("modifier", 6, "text", "весной", "dateval", List.of(0, 0, 0, false))))
			.isEqualTo("весной");
	}

	private static Map<String, Object> stored(Draft.Date date) {
		return Map.of("modifier", date.modifier, "quality", date.quality, "calendar", date.calendar, "dateval",
				date.dateval, "text", date.text);
	}

}

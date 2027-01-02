package io.github.nixel2007.gramps.edit;

import java.time.DateTimeException;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.nixel2007.gramps.api.Draft;

import org.springframework.util.StringUtils;

/**
 * Dates in the same words in which Gramps Web shows them.
 */
public final class DateText {

	/**
	 * Goes after the word "date" in the descriptions of the tools.
	 */
	public static final String FORMAT = "as the tools show it: 1769-03-18, 1769-03, 1769, about 1733, before 1800, "
			+ "after 1800, between 1782 and 1816, from 1782 to 1790, from 1782, to 1790. Put estimated or calculated "
			+ "in front and (Julian) at the end if needed: estimated about 1733 (Julian)";

	private static final Pattern DATE = Pattern.compile("(?:(?<quality>estimated|calculated) )?"
			+ "(?:(?<modifier>about|before|after) (?<one>[\\d-]+)|between (?<earliest>[\\d-]+) and (?<latest>[\\d-]+)"
			+ "|from (?<start>[\\d-]+) to (?<end>[\\d-]+)|from (?<from>[\\d-]+)|to (?<to>[\\d-]+)|(?<plain>[\\d-]+))"
			+ "(?<julian> \\(Julian\\))?", Pattern.CASE_INSENSITIVE);

	private static final Pattern DAY = Pattern.compile("(\\d{1,4})(?:-(\\d{2})(?:-(\\d{2}))?)?");

	private static final Map<String, Integer> QUALITIES = Map.of("estimated", 1, "calculated", 2);

	private static final Map<String, Integer> MODIFIERS = Map.of("before", 1, "after", 2, "about", 3);

	private static final List<String> QUALITY_WORDS = List.of("", "estimated ", "calculated ");

	/**
	 * In the order of Gramps. The tools take only the first two.
	 */
	private static final List<String> CALENDARS = List.of("Gregorian", "Julian", "Hebrew", "French Republican",
			"Persian", "Islamic", "Swedish");

	private static final int RANGE = 4;

	private static final int SPAN = 5;

	private static final int ONLY_TEXT = 6;

	private static final int FROM = 7;

	private static final int TO = 8;

	private DateText() {
	}

	/**
	 * @param text an empty one means that there is no date
	 */
	public static Draft.Date parse(String text) {
		if (text.isBlank()) {
			return date(0, 0, false, List.of(0, 0, 0, false));
		}
		String line = text.strip().replaceAll("\\s+", " ");
		Matcher found = DATE.matcher(line);
		if (!found.matches()) {
			throw notUnderstood(text);
		}
		boolean julian = found.group("julian") != null;
		int quality = value(QUALITIES, found.group("quality"));
		List<Object> days = new ArrayList<>();
		for (String group : List.of("one", "earliest", "latest", "start", "end", "from", "to", "plain")) {
			if (found.group(group) != null) {
				days.addAll(day(found.group(group), julian, text));
			}
		}
		if (days.size() > 4 && first(days.subList(0, 4)) > last(days.subList(4, 8))) {
			throw notUnderstood(text);
		}
		return date(modifier(found), quality, julian, days);
	}

	/**
	 * @param date as Gramps stores it
	 * @return null if there is no date
	 */
	public static String text(Map<?, ?> date) {
		List<?> days = (List<?>) date.get("dateval");
		if (days == null || number(date, "modifier") == ONLY_TEXT || days.size() < 4) {
			return StringUtils.hasText((String) date.get("text")) ? (String) date.get("text") : null;
		}
		String first = day(days.subList(0, 4));
		if (first == null) {
			return null;
		}
		String second = (days.size() > 4) ? day(days.subList(4, days.size())) : null;
		String text = switch (number(date, "modifier")) {
			case 1 -> "before " + first;
			case 2 -> "after " + first;
			case 3 -> "about " + first;
			case RANGE -> "between " + first + " and " + second;
			case SPAN -> "from " + first + " to " + second;
			case FROM -> "from " + first;
			case TO -> "to " + first;
			default -> first;
		};
		int calendar = number(date, "calendar");
		return QUALITY_WORDS.get(number(date, "quality")) + text
				+ ((calendar > 0 && calendar < CALENDARS.size()) ? " (" + CALENDARS.get(calendar) + ")" : "");
	}

	private static int number(Map<?, ?> date, String field) {
		return (date.get(field) instanceof Number number) ? number.intValue() : 0;
	}

	/**
	 * @return null for an empty date
	 */
	private static String day(List<?> parts) {
		int day = ((Number) parts.get(0)).intValue();
		int month = ((Number) parts.get(1)).intValue();
		int year = ((Number) parts.get(2)).intValue();
		if (year == 0 && month == 0 && day == 0) {
			return null;
		}
		String written = Boolean.TRUE.equals(parts.get(3)) ? doubleYear(year) : String.valueOf(year);
		if (day != 0) {
			return written + "-%02d-%02d".formatted(month, day);
		}
		return written + ((month != 0) ? "-%02d".formatted(month) : "");
	}

	/**
	 * Where the year began in March, dates before that day are written with both years: 1721/2.
	 */
	private static String doubleYear(int year) {
		int changedDigits = 10;
		if (year % 100 == 0) {
			changedDigits = 1000;
		}
		else if (year % 10 == 0) {
			changedDigits = 100;
		}
		return (year - 1) + "/" + year % changedDigits;
	}

	/**
	 * @return the first day that a date may mean, as a number that grows with time. 1816 may
	 * begin in January
	 */
	private static int first(List<Object> date) {
		return number(date, 0, 0);
	}

	private static int last(List<Object> date) {
		return number(date, 31, 12);
	}

	private static int number(List<Object> date, int unknownDay, int unknownMonth) {
		int day = (int) date.get(0);
		int month = (int) date.get(1);
		return (int) date.get(2) * 10000 + ((month != 0) ? month : unknownMonth) * 100
				+ ((day != 0) ? day : unknownDay);
	}

	private static int modifier(Matcher found) {
		if (found.group("earliest") != null) {
			return RANGE;
		}
		if (found.group("start") != null) {
			return SPAN;
		}
		if (found.group("from") != null) {
			return FROM;
		}
		return (found.group("to") != null) ? TO : value(MODIFIERS, found.group("modifier"));
	}

	private static int value(Map<String, Integer> values, String word) {
		return (word != null) ? values.get(word.toLowerCase(java.util.Locale.ROOT)) : 0;
	}

	/**
	 * @return the day, the month, the year and whether the year is a double one
	 */
	private static List<Object> day(String text, boolean julian, String all) {
		Matcher found = DAY.matcher(text);
		if (!found.matches()) {
			throw notUnderstood(all);
		}
		int year = Integer.parseInt(found.group(1));
		int month = (found.group(2) != null) ? Integer.parseInt(found.group(2)) : 0;
		int day = (found.group(3) != null) ? Integer.parseInt(found.group(3)) : 0;
		boolean exists = year > 0 && (found.group(2) == null || isMonth(month))
				&& (found.group(3) == null || (day > 0 && day <= length(year, month, julian)));
		if (!exists) {
			throw notUnderstood(all);
		}
		return List.of(day, month, year, false);
	}

	private static boolean isMonth(int month) {
		return month >= 1 && month <= 12;
	}

	private static int length(int year, int month, boolean julian) {
		try {
			// In the Julian calendar every fourth year is a leap one, like 2000 here
			return YearMonth.of(julian ? 2000 + year % 4 : year, month).lengthOfMonth();
		}
		catch (DateTimeException ex) {
			return 0;
		}
	}

	private static Draft.Date date(int modifier, int quality, boolean julian, List<Object> days) {
		Draft.Date date = new Draft.Date();
		date.kind = "Date";
		date.modifier = modifier;
		date.quality = quality;
		date.calendar = julian ? 1 : 0;
		date.dateval = days;
		date.text = "";
		return date;
	}

	private static IllegalArgumentException notUnderstood(String text) {
		return new IllegalArgumentException("There is no such date: " + text + ". Write it " + FORMAT + ".");
	}

}

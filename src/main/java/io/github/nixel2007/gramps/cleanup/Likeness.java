package io.github.nixel2007.gramps.cleanup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.Gramps;
import io.github.nixel2007.gramps.view.PersonView.Relative;
import io.github.nixel2007.gramps.view.TreeReader.Namesake;

/**
 * How much two people look like one. It knows no rules of any language: a few different
 * letters at the end or in the middle of a surname are enough for spelling mistakes as well
 * as for male and female forms.
 *
 * @param score the more, the more likely
 */
record Likeness(int score, List<String> reasons) {

	/**
	 * People with the same name who were born or died further apart are different.
	 */
	private static final int MAX_YEARS = 5;

	private static final int CLOSE_YEARS = 2;

	/**
	 * @param namesAreEnough whether to take people about whom nothing but the names is known
	 * @return empty if they are different, or if too little is known
	 */
	static Optional<Likeness> of(Person first, Person second, boolean namesAreEnough) {
		if (!sameSex(first.sex, second.sex) || first.death.isBefore(second.birth)
				|| second.death.isBefore(first.birth)) {
			return Optional.empty();
		}
		int births = first.birth.apart(second.birth);
		int deaths = first.death.apart(second.death);
		if (births > MAX_YEARS || deaths > MAX_YEARS) {
			return Optional.empty();
		}
		int names = first.names.stream()
			.flatMap((name) -> second.names.stream().map((other) -> name.likeness(other)))
			.max(Integer::compare)
			.orElse(0);
		if (names == 0) {
			return Optional.empty();
		}
		List<String> reasons = new ArrayList<>();
		boolean sameName = first.names.stream()
			.anyMatch((name) -> second.names.stream().anyMatch((other) -> name.isSame(other)));
		reasons.add(sameName ? "the same name" : "similar names");
		int facts = 0;
		if (first.birth.isKnown() && second.birth.isKnown()) {
			reasons.add(first.birth.isExact() && second.birth.isExact() ? "born " + apart(births)
					: "the dates of birth " + agreement(births));
			facts += (births <= CLOSE_YEARS) ? 3 : 1;
		}
		if (first.death.isKnown() && second.death.isKnown()) {
			reasons.add(first.death.isExact() && second.death.isExact() ? "died " + apart(deaths)
					: "the dates of death " + agreement(deaths));
			facts += (deaths <= CLOSE_YEARS) ? 3 : 1;
		}
		if (!Collections.disjoint(first.parentFamilies, second.parentFamilies)) {
			reasons.add("the same parents");
			facts += 3;
		}
		return (facts > 0 || namesAreEnough) ? Optional.of(new Likeness(names + facts, reasons)) : Optional.empty();
	}

	private static String apart(int years) {
		return (years == 0) ? "in the same year" : "at most " + years + " years apart";
	}

	private static String agreement(int years) {
		return (years == 0) ? "agree" : "almost agree";
	}

	private static boolean sameSex(String first, String second) {
		return first.equals(second) || "unknown".equals(first) || "unknown".equals(second);
	}

	/**
	 * Everything about a person that is compared, prepared once.
	 */
	static final class Person {

		private final Relative view;

		private final String sex;

		private final List<Words> names;

		private final List<String> firstNames;

		private final Years birth;

		private final Years death;

		private final List<String> parentFamilies;

		Person(Namesake person) {
			this.view = person.person();
			this.sex = person.sex();
			this.names = person.names().stream().map(Words::of).filter((name) -> name.first() != null).distinct().toList();
			this.firstNames = this.names.stream().map(Words::first).distinct().toList();
			this.birth = Years.of(person.birth());
			this.death = Years.of(person.death());
			this.parentFamilies = person.parentFamilies();
		}

		Relative view() {
			return this.view;
		}

		/**
		 * @return first given names. Only people with the same one are worth comparing
		 */
		List<String> firstNames() {
			return this.firstNames;
		}

	}

	/**
	 * @param first null if the given name is not known
	 * @param second a patronymic or a middle name; null if there is none
	 * @param surname empty if it is not known
	 */
	private record Words(String first, String second, String surname) {

		private static final Pattern BETWEEN_WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");

		private static final int SHORT = 5;

		private static final int LONG = 8;

		static Words of(Gramps.Name name) {
			List<String> given = words(name.firstName());
			String surname = name.surnameList()
				.stream()
				.flatMap((one) -> words(one.surname()).stream())
				.collect(Collectors.joining(" "));
			return new Words(given.isEmpty() ? null : given.getFirst(), (given.size() > 1) ? given.get(1) : null,
					surname);
		}

		private static List<String> words(String text) {
			return Stream.ofNullable(text)
				.flatMap((line) -> BETWEEN_WORDS.splitAsStream(line.toLowerCase(Locale.ROOT).replace('ё', 'е')))
				.filter((word) -> !word.isEmpty())
				.toList();
		}

		boolean isSame(Words other) {
			return this.surname.equals(other.surname) && likeness(other) > 0;
		}

		/**
		 * @return 0 if these are names of different people
		 */
		int likeness(Words other) {
			if (!Objects.equals(this.first, other.first)) {
				return 0;
			}
			boolean bothHaveSecond = this.second != null && other.second != null;
			if (bothHaveSecond && !isSameBeginning(this.second, other.second)) {
				return 0;
			}
			int second = bothHaveSecond ? 2 : 0;
			if (this.surname.isEmpty() || other.surname.isEmpty()) {
				return second;
			}
			if (this.surname.equals(other.surname)) {
				return second + 2;
			}
			return isSimilar(this.surname, other.surname) ? second + 1 : 0;
		}

		/**
		 * A patronymic may be short, full or have another last letter: Petrov and Petrovich.
		 */
		private static boolean isSameBeginning(String first, String second) {
			int shorter = Math.min(first.length(), second.length());
			int same = 0;
			while (same < shorter && first.charAt(same) == second.charAt(same)) {
				same++;
			}
			return same == shorter || same >= Math.max(first.length(), second.length()) - 1;
		}

		private static boolean isSimilar(String first, String second) {
			int length = Math.max(first.length(), second.length());
			if (length < SHORT) {
				return false;
			}
			return distance(first, second) <= ((length < LONG) ? 1 : 2);
		}

		/**
		 * @return how many letters to add, to drop or to replace to get one word from the other
		 */
		private static int distance(String first, String second) {
			int[] previous = new int[second.length() + 1];
			for (int j = 0; j < previous.length; j++) {
				previous[j] = j;
			}
			for (int i = 1; i <= first.length(); i++) {
				int[] current = new int[previous.length];
				current[0] = i;
				for (int j = 1; j < current.length; j++) {
					int replaced = previous[j - 1] + ((first.charAt(i - 1) == second.charAt(j - 1)) ? 0 : 1);
					current[j] = Math.min(replaced, Math.min(previous[j], current[j - 1]) + 1);
				}
				previous = current;
			}
			return previous[second.length()];
		}

	}

	/**
	 * Years that a date may mean.
	 *
	 * @param isExact whether it is one year and not about it
	 */
	private record Years(int from, int to, boolean isExact) {

		/**
		 * A double year, 1721/2 or 1699/700, is the second one.
		 */
		private static final String LONG_YEAR = "(?<![\\p{L}\\d/-])(?<long>\\d{3,4})(?<double>/\\d{1,3})?(?!\\d)";

		/**
		 * One or two digits may be a day as well, so they are a year only where Gramps itself
		 * writes one: 99-01-12, about 99, between 95 and 99.
		 */
		private static final String SHORT_YEAR = "(?:^|(?<=\\b(?:before|after|about|between|and|from|to|estimated|calculated) ))"
				+ "(?<short>\\d{1,2})(?=$|-\\d| \\(| and | to )";

		private static final Pattern YEAR = Pattern.compile(LONG_YEAR + "|" + SHORT_YEAR);

		private static final int EVER = 100_000;

		private static final Years UNKNOWN = new Years(-EVER, EVER, false);

		static Years of(String date) {
			List<Integer> years = Stream.ofNullable(date)
				.flatMap((text) -> YEAR.matcher(text).results())
				.map((year) -> (year.group("long") != null)
						? Integer.parseInt(year.group("long")) + ((year.group("double") != null) ? 1 : 0)
						: Integer.parseInt(year.group("short")))
				.toList();
			if (years.isEmpty()) {
				return UNKNOWN;
			}
			boolean single = years.size() == 1;
			boolean isOpenBefore = single && (date.contains("before ") || date.startsWith("to ") || date.contains(" to "));
			boolean isOpenAfter = single && (date.contains("after ") || date.contains("from "));
			// Words come first only if the date is not exact: about 1733
			return new Years(isOpenBefore ? -EVER : Collections.min(years), isOpenAfter ? EVER : Collections.max(years),
					single && Character.isDigit(date.charAt(0)));
		}

		boolean isKnown() {
			return this.from > -EVER && this.to < EVER;
		}

		boolean isBefore(Years other) {
			return this.to < other.from;
		}

		int apart(Years other) {
			return Math.max(0, Math.max(other.from - this.to, this.from - other.to));
		}

	}

}

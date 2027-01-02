package io.github.nixel2007.gramps.view;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.Gramps;

import org.springframework.util.StringUtils;

/**
 * How records are called everywhere: the ID and the name in one text.
 */
final class Names {

	private static final int MAX_LENGTH = 80;

	private Names() {
	}

	/**
	 * @return null if there is neither an ID nor a name
	 */
	static String withId(String id, String name) {
		String text = join(" ", id, name);
		return text.isEmpty() ? null : text;
	}

	static String person(Gramps.Profile person) {
		return join(" ", person.nameGiven(), person.nameSurname(), person.nameSuffix());
	}

	/**
	 * @return names with their kinds, for example {@code Anna Garner (Married Name)}
	 */
	static List<String> othersWithKinds(Gramps.Entry person) {
		return person.alternateNames().stream().map((name) -> other(name) + " (" + name.type() + ")").toList();
	}

	static List<String> others(Gramps.Entry person) {
		return person.alternateNames().stream().map(Names::other).toList();
	}

	private static String other(Gramps.Name name) {
		String surnames = name.surnameList()
			.stream()
			.map((surname) -> join(" ", surname.prefix(), surname.surname()))
			.collect(Collectors.joining(" "));
		return join(" ", name.firstName(), surnames, name.suffix());
	}

	static String family(Gramps.Profile family) {
		return Stream.of(family.father(), family.mother())
			.filter((parent) -> parent != null && parent.grampsId() != null)
			.map(Names::person)
			.collect(Collectors.joining(" & "));
	}

	static String place(Gramps.Profile place) {
		return Stream.concat(Stream.of(place.name()), place.parentPlaces().stream().map(Gramps.Profile::name))
			.filter(StringUtils::hasText)
			.collect(Collectors.joining(", "));
	}

	static String citation(Gramps.Profile citation) {
		return join(", ", (citation.source() != null) ? citation.source().title() : null, citation.page());
	}

	static String record(Gramps.Entry entry) {
		Gramps.Profile profile = entry.profile();
		if (entry.title() != null && (profile == null || profile.name() == null)) {
			return entry.title();
		}
		if (entry.desc() != null) {
			return entry.desc();
		}
		if (entry.text() != null) {
			return shortened(entry.text().string());
		}
		return (profile != null) ? profile(profile) : "";
	}

	/**
	 * The kind is not written in a profile, so it is recognized by the fields.
	 */
	static String profile(Gramps.Profile profile) {
		if (profile.summary() != null) {
			return profile.summary();
		}
		if (profile.source() != null) {
			return citation(profile);
		}
		if (profile.name() != null) {
			return place(profile);
		}
		if (profile.father() != null || profile.mother() != null) {
			return family(profile);
		}
		return person(profile);
	}

	/**
	 * @return for example {@code 1855-06-21, Great Falls}; null if nothing is known
	 */
	static String when(Gramps.Profile event) {
		if (event == null) {
			return null;
		}
		String text = join(", ", event.date(), event.place());
		return text.isEmpty() ? null : text;
	}

	static String shortened(String text) {
		String line = text.strip().replaceAll("\\s+", " ");
		return (line.length() <= MAX_LENGTH) ? line : line.substring(0, MAX_LENGTH).stripTrailing() + "…";
	}

	/**
	 * Empty parts are not worth showing to an agent.
	 */
	static String textOrNull(String text) {
		return StringUtils.hasText(text) ? text : null;
	}

	static <T> List<T> orNull(List<T> list) {
		return list.isEmpty() ? null : list;
	}

	private static String join(String separator, String... parts) {
		return Stream.of(parts).filter(StringUtils::hasText).collect(Collectors.joining(separator));
	}

}

package io.github.nixel2007.gramps.api;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A record as an agent names it: a Gramps ID, usually followed by the name of the record.
 * The name lets a person see what the call is about and lets the server notice a wrong ID.
 */
public record RecordId(RecordType type, String id, String name) {

	private static final Pattern FORMAT = Pattern.compile("\\s*([A-Z])(\\d+)(?:\\s+(.*?))?\\s*", Pattern.DOTALL);

	private static final Pattern NOT_LETTERS = Pattern.compile("[^\\p{L}]+");

	public static RecordId parse(String text) {
		Matcher matcher = FORMAT.matcher(text);
		RecordType type = matcher.matches() ? RecordType.ofLetter(matcher.group(1).charAt(0)) : null;
		if (type == null) {
			throw new IllegalArgumentException("\"" + text
					+ "\" does not start with a Gramps ID such as I0044. Find the record with search_tree first.");
		}
		return new RecordId(type, matcher.group(1) + matcher.group(2), matcher.group(3));
	}

	public RecordId require(RecordType expected) {
		if (this.type != expected) {
			throw new IllegalArgumentException(
					this.id + " is " + this.type.withArticle() + ", not " + expected.withArticle() + ".");
		}
		return this;
	}

	/**
	 * A part of the name is enough, but every word of it must be there.
	 * @param actual the name of the record in the tree
	 * @param otherNames the names it also has
	 */
	public void requireName(String actual, List<String> otherNames) {
		if (this.name == null) {
			return;
		}
		Set<String> known = words(actual + " " + String.join(" ", otherNames));
		if (!known.containsAll(words(this.name))) {
			throw new IllegalArgumentException(this.id + " is " + actual + ", not " + this.name
					+ ". Check the ID, for example with search_tree.");
		}
	}

	private static Set<String> words(String text) {
		return Arrays.stream(NOT_LETTERS.split(text.toLowerCase(Locale.ROOT).replace('ё', 'е')))
			.filter((word) -> !word.isEmpty())
			.collect(Collectors.toSet());
	}

}

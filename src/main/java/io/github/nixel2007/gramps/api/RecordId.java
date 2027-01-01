package io.github.nixel2007.gramps.api;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A record as an agent names it: a Gramps ID, usually followed by the name of the record.
 * The name lets a person see what the call is about and lets the server notice a wrong ID.
 */
public record RecordId(RecordType type, String id, String name) {

	/**
	 * Numbers count too: books and archive files often differ only in them.
	 */
	private static final Pattern BETWEEN_WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");

	/**
	 * @param type the ID does not tell it: everybody may set up their own format of IDs
	 */
	public static RecordId parse(String text, RecordType type) {
		String[] parts = text.strip().split("\\s+", 2);
		return new RecordId(type, parts[0], (parts.length > 1) ? parts[1] : null);
	}

	/**
	 * Takes the type from the ID, which is possible if it has the usual format.
	 */
	public static RecordId parse(String text) {
		RecordId id = parse(text, null);
		RecordType type = RecordType.ofUsualId(id.id());
		if (type == null) {
			throw new IllegalArgumentException("The ID " + id.id() + " does not tell the kind of the record. "
					+ "Give the kind in type, or find the record with search_tree.");
		}
		return new RecordId(type, id.id(), id.name());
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
		return Arrays.stream(BETWEEN_WORDS.split(text.toLowerCase(Locale.ROOT).replace('ё', 'е')))
			.filter((word) -> !word.isEmpty())
			.collect(Collectors.toSet());
	}

}

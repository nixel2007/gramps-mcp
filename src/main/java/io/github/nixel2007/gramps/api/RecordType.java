package io.github.nixel2007.gramps.api;

import java.util.Arrays;

/**
 * Kinds of records in a tree. By default a Gramps ID starts with the letter of its kind.
 */
public enum RecordType {

	PERSON('I', "people", "a person"), FAMILY('F', "families", "a family"), EVENT('E', "events", "an event"),
	PLACE('P', "places", "a place"), SOURCE('S', "sources", "a source"), CITATION('C', "citations", "a citation"),
	REPOSITORY('R', "repositories", "a repository"), NOTE('N', "notes", "a note"), MEDIA('O', "media", "a media file");

	private final char letter;

	private final String collection;

	private final String withArticle;

	RecordType(char letter, String collection, String withArticle) {
		this.letter = letter;
		this.collection = collection;
		this.withArticle = withArticle;
	}

	/**
	 * @return null if the ID does not look like the ones that Gramps makes by default
	 */
	static RecordType ofUsualId(String id) {
		if (!id.matches("[A-Z]\\d+")) {
			return null;
		}
		return Arrays.stream(values()).filter((type) -> type.letter == id.charAt(0)).findFirst().orElse(null);
	}

	/**
	 * @return the part of the address in the API of Gramps Web
	 */
	String collection() {
		return this.collection;
	}

	public String withArticle() {
		return this.withArticle;
	}

	/**
	 * @return the name that people and the search of Gramps Web use
	 */
	public String label() {
		return name().toLowerCase(java.util.Locale.ROOT);
	}

}

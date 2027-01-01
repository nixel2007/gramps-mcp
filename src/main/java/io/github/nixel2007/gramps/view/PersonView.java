package io.github.nixel2007.gramps.view;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import org.jspecify.annotations.Nullable;

/**
 * A person with everything around them. Every record is its ID and name in one text.
 *
 * @param parents families where this person is a child, the main one first
 * @param families families where this person is a parent or a spouse
 */
@JsonInclude(Include.NON_NULL)
public record PersonView(String person, String sex, @Nullable List<String> otherNames,
		@Nullable List<EventView> events, @Nullable List<ParentsView> parents, @Nullable List<SpouseView> families,
		@Nullable List<String> sources, @Nullable List<NoteView> notes, @Nullable List<String> media,
		@Nullable List<String> attributes, @Nullable List<String> links) {

	/**
	 * @param role of the person in the event; the one it happened to is Primary
	 * @param description what is written in the event itself
	 */
	@JsonInclude(Include.NON_NULL)
	public record EventView(String event, @Nullable String date, @Nullable String place, @Nullable String role,
			@Nullable String description, @Nullable List<String> sources) {
	}

	/**
	 * @param birth when and where
	 * @param death when and where
	 */
	@JsonInclude(Include.NON_NULL)
	public record Relative(String person, @Nullable String birth, @Nullable String death) {
	}

	@JsonInclude(Include.NON_NULL)
	public record ParentsView(String family, @Nullable Relative father, @Nullable Relative mother,
			@Nullable List<Relative> siblings) {
	}

	/**
	 * @param marriage when and where
	 */
	@JsonInclude(Include.NON_NULL)
	public record SpouseView(String family, @Nullable String relationship, @Nullable Relative spouse,
			@Nullable String marriage, @Nullable List<Relative> children) {
	}

	/**
	 * @param note the ID and the beginning of the text
	 */
	@JsonInclude(Include.NON_NULL)
	public record NoteView(String note, @Nullable String type) {
	}

}

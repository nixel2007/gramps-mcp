package io.github.nixel2007.gramps.view;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import org.jspecify.annotations.Nullable;

/**
 * @param total how many records fit, on all pages
 */
public record SearchView(int total, int page, List<FoundView> found) {

	/**
	 * @param record null for a tag without an ID
	 * @param date of an event or a citation
	 * @param birth of a person, when and where
	 * @param death of a person, when and where
	 */
	@JsonInclude(Include.NON_NULL)
	public record FoundView(String type, @Nullable String record, @Nullable String date, @Nullable String place,
			@Nullable String birth, @Nullable String death) {
	}

}

package io.github.nixel2007.gramps.edit;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import org.jspecify.annotations.Nullable;

/**
 * What an edit has done, for the agent and for the card that the person sees.
 *
 * @param record the record as it is called now
 * @param link the page of the record in Gramps Web
 * @param changes compared with what the tree held before the edit
 * @param alsoChanged other records that got a link to this one
 * @param warnings what the agent should tell the person
 */
@JsonInclude(Include.NON_NULL)
public record ChangeView(String record, Action action, String link, List<Change> changes,
		@Nullable List<String> alsoChanged, @Nullable List<String> warnings) {

	public enum Action {

		CREATED, CHANGED, UNCHANGED

	}

	/**
	 * @param before null if something is new
	 * @param after null if something is gone
	 */
	@JsonInclude(Include.NON_NULL)
	public record Change(String field, @Nullable String before, @Nullable String after) {
	}

}

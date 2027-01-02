package io.github.nixel2007.gramps.edit;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import org.jspecify.annotations.Nullable;

/**
 * A new event of a person or a family.
 */
public record EventInput(
		@JsonPropertyDescription("Kind of the event: Birth, Baptism, Death, Burial, Marriage, Census, Residence, "
				+ "Occupation, Military Service or another one that the tree has") String type,
		@Nullable @JsonPropertyDescription("Date " + DateText.FORMAT) String date,
		@Nullable @JsonPropertyDescription("ID and name of the place, e.g. P0001 WV, USA. Create it first if the tree "
				+ "does not have it") String place,
		@Nullable String description,
		@Nullable @JsonPropertyDescription("IDs and names of the citations that prove the event, e.g. C0974 Census "
				+ "1880, page 3") List<String> sources) {

	public EventInput {
		if (type == null || type.isBlank()) {
			throw new IllegalArgumentException("An event needs a type, for example Birth.");
		}
	}

}

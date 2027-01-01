package io.github.nixel2007.gramps.view;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.view.PersonView.NoteView;
import org.jspecify.annotations.Nullable;

/**
 * Any record except people and families.
 *
 * @param kind the kind of an event, a place, a note or a repository, for example Birth
 * @param partOf larger places around a place, the nearest first
 * @param usedIn records that link to this one; events there have no IDs
 * @param usedInTotal how many they are if usedIn does not hold them all
 */
@JsonInclude(Include.NON_NULL)
public record RecordView(String record, RecordType type, @Nullable String kind, @Nullable String date,
		@Nullable String place, @Nullable String description, @Nullable String author, @Nullable String publication,
		@Nullable String source, @Nullable String page, @Nullable String confidence, @Nullable String coordinates,
		@Nullable String file, @Nullable String text, @Nullable List<String> partOf,
		@Nullable List<ParticipantView> participants, @Nullable List<String> sources, @Nullable List<NoteView> notes,
		@Nullable List<String> media, @Nullable List<String> attributes, @Nullable List<String> links,
		@Nullable List<String> usedIn, @Nullable Integer usedInTotal) {

	/**
	 * @param family is there instead of a person for an event of a family
	 */
	@JsonInclude(Include.NON_NULL)
	public record ParticipantView(@Nullable String person, @Nullable String family, @Nullable String role) {
	}

}

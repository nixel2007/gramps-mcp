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
 * @param within larger places right around a place, for all times
 * @param partOf all larger places around a place, the nearest first
 * @param repositories where a source is kept and under which number
 * @param usedIn records that link to this one, one page of them
 * @param usedInTotal how many they are if there is more than one page
 */
@JsonInclude(Include.NON_NULL)
public record RecordView(String record, RecordType type, @Nullable String kind, @Nullable String date,
		@Nullable String place, @Nullable String description, @Nullable String author, @Nullable String publication,
		@Nullable String source, @Nullable String page, @Nullable String confidence, @Nullable String coordinates,
		@Nullable String file, @Nullable String text, @Nullable List<WithinView> within,
		@Nullable List<String> partOf, @Nullable List<KeptInView> repositories,
		@Nullable List<ParticipantView> participants, @Nullable List<String> sources, @Nullable List<NoteView> notes,
		@Nullable List<String> media, @Nullable List<String> attributes, @Nullable List<String> links,
		@Nullable List<String> usedIn, @Nullable Integer usedInTotal) {

	/**
	 * @param date when the larger place had this one in it, if it was not always so
	 */
	@JsonInclude(Include.NON_NULL)
	public record WithinView(String place, @Nullable String date) {
	}

	@JsonInclude(Include.NON_NULL)
	public record KeptInView(String repository, @Nullable String callNumber) {
	}

	/**
	 * @param family is there instead of a person for an event of a family
	 */
	@JsonInclude(Include.NON_NULL)
	public record ParticipantView(@Nullable String person, @Nullable String family, @Nullable String role) {
	}

}

package io.github.nixel2007.gramps.edit;

import java.util.List;
import java.util.stream.Stream;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import org.jspecify.annotations.Nullable;

/**
 * What an edit has done, for the agent and for the card that the person sees.
 *
 * @param record the record as it is called now; null if the edit is not about a single one,
 * then the lists below name them all
 * @param link the page of the record in Gramps Web
 * @param changes compared with what the tree held before the edit
 * @param deleted records that are gone
 * @param restored records that are in the tree again
 * @param alsoChanged other records that got a link, lost one or have changed in another way
 * @param unused records that nothing links to any more. They are still in the tree
 * @param warnings what the agent should tell the person
 */
@JsonInclude(Include.NON_EMPTY)
public record ChangeView(@Nullable String record, Action action, @Nullable String link, @Nullable List<Change> changes,
		@Nullable List<String> deleted, @Nullable List<String> restored, @Nullable List<String> alsoChanged,
		@Nullable List<String> unused, @Nullable List<String> warnings) {

	public enum Action {

		CREATED, CHANGED, UNCHANGED, DELETED, MERGED, UNDONE

	}

	/**
	 * @param before null if something is new
	 * @param after null if something is gone
	 */
	@JsonInclude(Include.NON_NULL)
	public record Change(String field, @Nullable String before, @Nullable String after) {
	}

	/**
	 * @return an edit that is not about a single record
	 */
	public static ChangeView ofMany(Action action, List<String> deleted, List<String> restored,
			List<String> alsoChanged, List<String> unused, List<String> warnings) {
		return new ChangeView(null, action, null, null, deleted, restored, alsoChanged, unused, warnings);
	}

	public ChangeView withDeleted(List<String> records) {
		return new ChangeView(this.record, this.action, this.link, this.changes, records, this.restored,
				this.alsoChanged, this.unused, this.warnings);
	}

	public ChangeView withWarning(String warning) {
		return new ChangeView(this.record, this.action, this.link, this.changes, this.deleted, this.restored,
				this.alsoChanged, this.unused,
				Stream.concat(Stream.ofNullable(this.warnings).flatMap(List::stream), Stream.of(warning)).toList());
	}

}

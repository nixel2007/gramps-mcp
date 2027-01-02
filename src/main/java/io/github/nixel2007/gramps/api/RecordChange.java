package io.github.nixel2007.gramps.api;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.springframework.util.StringUtils;

/**
 * A record before and after an edit, as Gramps itself stores it.
 *
 * @param kind the class of the record in Gramps, for example Person. There are more of them
 * than {@link RecordType}s: a tag is one too
 * @param before empty for a new record
 * @param after empty for a deleted record
 */
public record RecordChange(String kind, String handle, Map<String, Object> before, Map<String, Object> after) {

	public RecordChange {
		before = (before != null) ? before : Map.of();
		after = (after != null) ? after : Map.of();
	}

	/**
	 * Gramps may save a record several times in one edit. Only the first and the last state
	 * matter, and a record that came and went does not matter at all.
	 */
	public static List<RecordChange> merged(Collection<RecordChange> changes) {
		Map<String, RecordChange> merged = new LinkedHashMap<>();
		changes.forEach((change) -> merged.merge(change.kind() + "/" + change.handle(), change,
				(first, last) -> new RecordChange(first.kind(), first.handle(), first.before(), last.after())));
		return merged.values().stream().filter((change) -> !(change.isNew() && change.isGone())).toList();
	}

	/**
	 * @return the class of such records in Gramps
	 */
	public static String kind(RecordType type) {
		return StringUtils.capitalize(type.label());
	}

	public boolean isNew() {
		return this.before.isEmpty();
	}

	public boolean isGone() {
		return this.after.isEmpty();
	}

	/**
	 * @return the latest known state
	 */
	public Map<String, Object> latest() {
		return isGone() ? this.before : this.after;
	}

	public String grampsId() {
		return Objects.toString(latest().get("gramps_id"), null);
	}

	/**
	 * @return what the record can be called without asking Gramps Web
	 */
	public String label() {
		return this.kind.toLowerCase(Locale.ROOT) + " " + Objects.requireNonNullElse(grampsId(), this.handle);
	}

	/**
	 * @return null if this server does not work with such records
	 */
	public RecordType type() {
		try {
			return RecordType.valueOf(this.kind.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

}

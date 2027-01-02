package io.github.nixel2007.gramps.edit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.nixel2007.gramps.edit.ChangeView.Change;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Component;

/**
 * Compares a record before and after an edit, as the tools show it. So the changes are
 * what really got into the tree and not what the edit meant to do.
 */
@Component
public class Changes {

	private static final TypeReference<Map<String, Object>> FIELDS = new TypeReference<>() {
	};

	/**
	 * These belong to other records. Families of a person even have the name of the person.
	 */
	private static final Set<String> OF_OTHERS = Set.of("usedIn", "usedInTotal", "parents", "families");

	private static final Set<String> USERS = Set.of("usedIn", "usedInTotal");

	private static final int MAX_LENGTH = 400;

	private static final int CONTEXT = 60;

	private final JsonMapper json;

	Changes(JsonMapper json) {
		this.json = json;
	}

	/**
	 * @param before null for a new record
	 */
	public List<Change> between(Object before, Object after) {
		return between(before, after, (before != null) ? OF_OTHERS : Set.of());
	}

	/**
	 * After a merge the families matter too: that is where the duplicate was.
	 */
	List<Change> afterMerge(Object before, Object after) {
		return between(before, after, USERS);
	}

	private List<Change> between(Object before, Object after, Set<String> except) {
		Map<String, Object> old = (before != null) ? this.json.convertValue(before, FIELDS) : Map.of();
		Map<String, Object> current = this.json.convertValue(after, FIELDS);
		Set<String> fields = new LinkedHashSet<>(old.keySet());
		fields.addAll(current.keySet());
		fields.removeAll(except);
		List<Change> changes = new ArrayList<>();
		for (String field : fields) {
			changes.addAll(between(field, lines(old.get(field)), lines(current.get(field))));
		}
		return changes;
	}

	/**
	 * Lines that went are shown next to the ones that came.
	 */
	public static List<Change> between(String field, List<String> before, List<String> after) {
		List<String> gone = without(before, after);
		List<String> come = without(after, before);
		List<Change> changes = new ArrayList<>();
		for (int i = 0; i < Math.max(gone.size(), come.size()); i++) {
			changes.add(change(field, (i < gone.size()) ? gone.get(i) : null, (i < come.size()) ? come.get(i) : null));
		}
		return changes;
	}

	private static List<String> without(List<String> lines, List<String> others) {
		List<String> rest = new ArrayList<>(lines);
		others.forEach(rest::remove);
		return rest;
	}

	/**
	 * Only the part of a long text that has changed is worth reading.
	 */
	private static Change change(String field, String before, String after) {
		if (before == null || after == null) {
			return new Change(field, cut(before, 0), cut(after, 0));
		}
		int same = 0;
		while (same < Math.min(before.length(), after.length()) && before.charAt(same) == after.charAt(same)) {
			same++;
		}
		int start = (Math.max(before.length(), after.length()) > MAX_LENGTH) ? Math.max(0, same - CONTEXT) : 0;
		return new Change(field, cut(before, start), cut(after, start));
	}

	private static String cut(String text, int start) {
		if (text == null) {
			return null;
		}
		String rest = text.substring(Math.min(start, text.length()));
		return ((start > 0) ? "…" : "") + ((rest.length() > MAX_LENGTH) ? rest.substring(0, MAX_LENGTH) + "…" : rest);
	}

	private static List<String> lines(Object value) {
		if (value == null) {
			return List.of();
		}
		return (value instanceof Collection<?> list) ? list.stream().map(Changes::line).toList()
				: List.of(line(value));
	}

	private static String line(Object value) {
		return switch (value) {
			case Map<?, ?> fields -> joined(fields.values());
			case Collection<?> list -> joined(list);
			default -> value.toString();
		};
	}

	private static String joined(Collection<?> parts) {
		return parts.stream().filter(Objects::nonNull).map(Changes::line).collect(Collectors.joining(", "));
	}

}

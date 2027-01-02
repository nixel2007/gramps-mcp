package io.github.nixel2007.gramps.history;

import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.RecordChange;
import io.github.nixel2007.gramps.api.RecordType;

import org.springframework.util.StringUtils;

/**
 * Finds links to other records in a record as Gramps stores it.
 */
final class RecordLinks {

	/**
	 * Fields with handles of other records.
	 */
	static final Map<String, RecordType> FIELDS = Map.ofEntries(Map.entry("father_handle", RecordType.PERSON),
			Map.entry("mother_handle", RecordType.PERSON), Map.entry("child_ref_list", RecordType.PERSON),
			Map.entry("person_ref_list", RecordType.PERSON), Map.entry("family_list", RecordType.FAMILY),
			Map.entry("parent_family_list", RecordType.FAMILY), Map.entry("famc", RecordType.FAMILY),
			Map.entry("event_ref_list", RecordType.EVENT),
			Map.entry("citation_list", RecordType.CITATION), Map.entry("note_list", RecordType.NOTE),
			Map.entry("media_list", RecordType.MEDIA), Map.entry("place", RecordType.PLACE),
			Map.entry("placeref_list", RecordType.PLACE), Map.entry("source_handle", RecordType.SOURCE),
			Map.entry("reporef_list", RecordType.REPOSITORY));

	/**
	 * A link to a record in the text of a note.
	 */
	private static final Pattern TEXT_LINK = Pattern.compile("gramps://(\\w+)/handle/(.+)");

	private final Map<RecordType, Set<String>> handles = new EnumMap<>(RecordType.class);

	/**
	 * Takes the links of the record itself and of its parts: a name may have citations, a
	 * link may have notes, and a text may have links too.
	 */
	void addAll(Object part) {
		if (part instanceof Map<?, ?> fields) {
			if ("StyledTextTag".equals(fields.get("_class")) && fields.get("value") instanceof String address) {
				addTextLink(address);
			}
			fields.forEach((field, value) -> {
				RecordType type = FIELDS.get(field);
				if (type != null) {
					add(type, value);
				}
				addAll(value);
			});
		}
		else if (part instanceof Collection<?> parts) {
			parts.forEach(this::addAll);
		}
	}

	private void addTextLink(String address) {
		Matcher link = TEXT_LINK.matcher(address);
		if (link.matches()) {
			Stream.of(RecordType.values())
				.filter((type) -> RecordChange.kind(type).equals(link.group(1)))
				.forEach((type) -> add(type, link.group(2)));
		}
	}

	/**
	 * @param value a handle, a link with a handle or a list of them
	 */
	void add(RecordType type, Object value) {
		if (value instanceof Collection<?> list) {
			list.forEach((one) -> add(type, one));
		}
		else if (value instanceof Map<?, ?> link) {
			add(type, link.get("ref"));
		}
		else if (value instanceof String handle && StringUtils.hasText(handle)) {
			this.handles.computeIfAbsent(type, (key) -> new LinkedHashSet<>()).add(handle);
		}
	}

	void removeAll(RecordLinks others) {
		others.handles.forEach((type, handles) -> removeAll(type, handles));
	}

	void removeAll(Collection<String> handles) {
		this.handles.keySet().forEach((type) -> removeAll(type, handles));
	}

	private void removeAll(RecordType type, Collection<String> handles) {
		Set<String> own = this.handles.get(type);
		if (own != null) {
			own.removeAll(handles);
		}
	}

	Map<RecordType, Set<String>> handles() {
		return this.handles;
	}

}

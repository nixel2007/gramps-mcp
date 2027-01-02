package io.github.nixel2007.gramps.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Kinds of events, places and so on that the tree already has. Gramps takes any word and
 * makes a new kind of it, so a slip would go unnoticed.
 */
public class Kinds {

	private final Map<String, List<String>> known;

	private final List<String> warnings = new ArrayList<>();

	Kinds(Map<String, List<String>> known) {
		this.known = known;
	}

	/**
	 * @param list how Gramps Web calls the list, for example event_types
	 * @return the same kind as the tree spells it
	 */
	public String of(String list, String text) {
		String wanted = text.strip();
		return this.known.getOrDefault(list, List.of())
			.stream()
			.filter(wanted::equalsIgnoreCase)
			.findFirst()
			.orElseGet(() -> {
				this.warnings.add(wanted + " is new among the " + list.replace('_', ' ')
						+ " of this tree. If that is not what was meant, edit the record.");
				return wanted;
			});
	}

	List<String> warnings() {
		return this.warnings;
	}

}

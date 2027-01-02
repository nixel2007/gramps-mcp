package io.github.nixel2007.gramps.cleanup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.cleanup.DuplicatesView.Pair;
import io.github.nixel2007.gramps.view.TreeReader;

import org.springframework.stereotype.Component;

/**
 * Looks for people who are in the tree twice. Gramps Web cannot do that, so everybody is
 * read and compared here.
 */
@Component
public class DuplicateFinder {

	private static final int PAGE_SIZE = 20;

	private final TreeReader reader;

	DuplicateFinder(TreeReader reader) {
		this.reader = reader;
	}

	/**
	 * @param text the person whose duplicates to look for; null for the whole tree
	 */
	public DuplicatesView find(String text, int page) {
		if (page < 1) {
			throw new IllegalArgumentException("Pages are counted from 1.");
		}
		String wanted = (text != null) ? this.reader.find(text, RecordType.PERSON).record() : null;
		List<Likeness.Person> everybody = this.reader.everybody().stream().map(Likeness.Person::new).toList();
		List<Found> found = (wanted != null) ? ofOne(wanted, everybody) : ofAll(everybody);
		List<Pair> pairs = found.stream()
			.sorted(Comparator.comparingInt((Found pair) -> pair.likeness().score()).reversed())
			.skip((page - 1L) * PAGE_SIZE)
			.limit(PAGE_SIZE)
			.map((pair) -> new Pair(pair.first().view(), pair.second().view(), pair.likeness().reasons()))
			.toList();
		return new DuplicatesView(found.size(), page, pairs);
	}

	private static List<Found> ofOne(String wanted, List<Likeness.Person> everybody) {
		Optional<Likeness.Person> person = everybody.stream()
			.filter((one) -> wanted.equals(one.view().person()))
			.findFirst();
		return person.stream()
			.flatMap((first) -> everybody.stream()
				.filter((second) -> second != first)
				.flatMap((second) -> Found.of(first, second, true).stream()))
			.toList();
	}

	private static List<Found> ofAll(List<Likeness.Person> everybody) {
		Map<String, List<Likeness.Person>> namesakes = new HashMap<>();
		everybody.forEach((person) -> person.firstNames()
			.forEach((name) -> namesakes.computeIfAbsent(name, (key) -> new ArrayList<>()).add(person)));
		List<Found> found = new ArrayList<>();
		// People with several given names meet each other more than once
		Set<Set<String>> compared = new HashSet<>();
		for (List<Likeness.Person> people : namesakes.values()) {
			for (int i = 0; i < people.size(); i++) {
				for (Likeness.Person second : people.subList(i + 1, people.size())) {
					Found.of(people.get(i), second, false)
						.filter((pair) -> compared
							.add(Set.of(pair.first().view().person(), pair.second().view().person())))
						.ifPresent(found::add);
				}
			}
		}
		return found;
	}

	private record Found(Likeness.Person first, Likeness.Person second, Likeness likeness) {

		static Optional<Found> of(Likeness.Person first, Likeness.Person second, boolean namesAreEnough) {
			return Likeness.of(first, second, namesAreEnough).map((likeness) -> new Found(first, second, likeness));
		}

	}

}

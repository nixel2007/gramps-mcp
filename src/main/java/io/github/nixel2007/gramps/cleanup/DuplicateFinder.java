package io.github.nixel2007.gramps.cleanup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Queue;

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

	/**
	 * To find a page, all the pairs before it are kept in the memory.
	 */
	private static final int MAX_PAGE = 500;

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
		if (page > MAX_PAGE) {
			throw new IllegalArgumentException("Only the first " + MAX_PAGE + " pages can be read, the most likely "
					+ "pairs are there. Give a person to find the duplicates of this one.");
		}
		String wanted = (text != null) ? this.reader.find(text, RecordType.PERSON).record() : null;
		List<Likeness.Person> everybody = this.reader.everybody().stream().map(Likeness.Person::new).toList();
		Best best = new Best((long) page * PAGE_SIZE);
		if (wanted != null) {
			compareOne(wanted, everybody, best);
		}
		else {
			compareAll(everybody, best);
		}
		List<Pair> pairs = best.found.stream()
			.sorted(Found.BEST_FIRST)
			.skip((page - 1L) * PAGE_SIZE)
			.map((pair) -> new Pair(pair.first().view(), pair.second().view(), pair.likeness().reasons()))
			.toList();
		return new DuplicatesView(best.total, page, pairs);
	}

	private static void compareOne(String wanted, List<Likeness.Person> everybody, Best best) {
		everybody.stream()
			.filter((one) -> wanted.equals(one.view().person()))
			.findFirst()
			.ifPresent((first) -> everybody.stream()
				.filter((second) -> second != first)
				.forEach((second) -> best.compare(first, second, true)));
	}

	private static void compareAll(List<Likeness.Person> everybody, Best best) {
		Map<String, List<Likeness.Person>> namesakes = new HashMap<>();
		everybody.forEach((person) -> person.firstNames()
			.forEach((name) -> namesakes.computeIfAbsent(name, (key) -> new ArrayList<>()).add(person)));
		namesakes.forEach((name, people) -> {
			for (int i = 0; i < people.size(); i++) {
				Likeness.Person first = people.get(i);
				people.subList(i + 1, people.size())
					.stream()
					.filter((second) -> name.equals(commonName(first, second)))
					.forEach((second) -> best.compare(first, second, false));
			}
		});
	}

	/**
	 * People with several given names meet each other more than once, but are compared only
	 * under the first name that they have in common.
	 */
	private static String commonName(Likeness.Person first, Likeness.Person second) {
		return first.firstNames().stream().filter(second.firstNames()::contains).findFirst().orElseThrow();
	}

	/**
	 * @param number the order in which the pairs were found
	 */
	private record Found(Likeness.Person first, Likeness.Person second, Likeness likeness, int number) {

		private static final Comparator<Found> BEST_FIRST = Comparator
			.comparingInt((Found pair) -> pair.likeness().score())
			.reversed()
			.thenComparingInt(Found::number);

	}

	/**
	 * Counts all pairs, but keeps only the most likely ones: a big tree may have millions.
	 */
	private static final class Best {

		private final long wanted;

		private final Queue<Found> found = new PriorityQueue<>(Found.BEST_FIRST.reversed());

		private int total;

		private Best(long wanted) {
			this.wanted = wanted;
		}

		private void compare(Likeness.Person first, Likeness.Person second, boolean namesAreEnough) {
			Likeness.of(first, second, namesAreEnough).ifPresent((likeness) -> {
				this.found.add(new Found(first, second, likeness, this.total++));
				if (this.found.size() > this.wanted) {
					this.found.remove();
				}
			});
		}

	}

}

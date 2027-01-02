package io.github.nixel2007.gramps.cleanup;

import java.util.List;

import io.github.nixel2007.gramps.view.PersonView.Relative;

/**
 * @param total how many pairs there are, on all pages
 * @param pairs the most likely first
 */
public record DuplicatesView(int total, int page, List<Pair> pairs) {

	/**
	 * @param reasons why they may be one person
	 */
	public record Pair(Relative first, Relative second, List<String> reasons) {
	}

}

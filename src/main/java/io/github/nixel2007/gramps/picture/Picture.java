package io.github.nixel2007.gramps.picture;

import java.awt.image.BufferedImage;

/**
 * What the agent is going to see instead of the original file.
 *
 * @param source the original, in words: how large it is or how many pages it has
 */
record Picture(BufferedImage image, String source) {

	static void requirePage(int number, int pages) {
		if (number < 1 || number > pages) {
			throw new IllegalArgumentException("There is no page " + number + ": the file has " + pages
					+ ((pages == 1) ? " page." : " pages."));
		}
	}

}

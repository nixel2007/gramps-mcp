package io.github.nixel2007.gramps.picture;

import java.awt.image.BufferedImage;

/**
 * What the agent is going to see instead of the original file.
 *
 * @param source the original, in words: how large it is or how many pages it has
 */
record Picture(BufferedImage image, String source) {
}

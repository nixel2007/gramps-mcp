package io.github.nixel2007.gramps.picture;

/**
 * What the agent wants to see.
 *
 * @param maxSide the longer side may not have more pixels
 */
record View(Region region, int maxSide) {

	View {
		if (maxSide < 1) {
			throw new IllegalArgumentException("maxSide has to be at least 1.");
		}
	}

	boolean isWhole() {
		return this.region.equals(Region.WHOLE);
	}

	/**
	 * @return by how much to scale a picture with this longer side. It is never enlarged
	 */
	double scale(double longerSide) {
		return Math.min(1, this.maxSide / longerSide);
	}

}

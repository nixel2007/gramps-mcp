package io.github.nixel2007.gramps.picture;

import java.awt.geom.Rectangle2D;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * A part of a picture, in percent of its width and height.
 */
public record Region(@JsonPropertyDescription("Left edge, from 0 to 100") int left,
		@JsonPropertyDescription("Upper edge, from 0 to 100") int top,
		@JsonPropertyDescription("Right edge, from 0 to 100") int right,
		@JsonPropertyDescription("Lower edge, from 0 to 100") int bottom) {

	static final Region WHOLE = new Region(0, 0, 100, 100);

	public Region {
		if (left < 0 || top < 0 || right > 100 || bottom > 100 || left >= right || top >= bottom) {
			throw new IllegalArgumentException("The region has to lie between 0 and 100 percent, left before right and "
					+ "top before bottom.");
		}
	}

	/**
	 * @return the same part of a page with this size
	 */
	Rectangle2D of(double width, double height) {
		return new Rectangle2D.Double(width * this.left / 100, height * this.top / 100,
				width * (this.right - this.left) / 100, height * (this.bottom - this.top) / 100);
	}

	@Override
	public String toString() {
		return equals(WHOLE) ? "the whole picture"
				: "from %d to %d %% of the width and from %d to %d %% of the height".formatted(this.left, this.right,
						this.top, this.bottom);
	}

}

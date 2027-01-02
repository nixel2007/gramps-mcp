package io.github.nixel2007.gramps.picture;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Optional;

import javax.imageio.IIOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.twelvemonkeys.image.ResampleOp;

/**
 * Reads a scan or a photo. Only those pixels get into memory that the answer needs.
 */
final class ImageFile {

	private ImageFile() {
	}

	/**
	 * The size as the person sees it.
	 *
	 * @param isTurned whether only EXIF tells how to turn the picture, so that a program that
	 * does not know EXIF shows it lying on its side
	 */
	record Size(int width, int height, boolean isTurned) {

		int longerSide() {
			return Math.max(this.width, this.height);
		}

		@Override
		public String toString() {
			return this.width + " × " + this.height + " pixels"
					+ (this.isTurned ? " after it is turned as its EXIF says" : "");
		}

	}

	/**
	 * @return empty if the format is not known here
	 */
	static Optional<Size> size(Path file) throws IOException {
		try {
			AffineTransform toStored = toStored(orientation(file));
			return Optional.of(read(file, (reader) -> size(reader, 0, toStored)));
		}
		catch (IIOException ex) {
			return Optional.empty();
		}
	}

	static Picture read(Path file, View view) throws IOException {
		AffineTransform toStored = toStored(orientation(file));
		return read(file, (reader) -> new Picture(turned(part(reader, 0, view, toStored), toStored),
				size(reader, 0, toStored).toString()));
	}

	/**
	 * A TIFF may hold a whole document.
	 * @param page from 1
	 */
	static Picture readPage(Path file, View view, int page) throws IOException {
		AffineTransform toStored = toStored(orientation(file));
		return read(file, (reader) -> {
			int pages = reader.getNumImages(true);
			Picture.requirePage(page, pages);
			return new Picture(turned(part(reader, page - 1, view, toStored), toStored),
					"page " + page + " of " + pages + ", " + size(reader, page - 1, toStored));
		});
	}

	private interface Reading<T> {

		T from(ImageReader reader) throws IOException;

	}

	private static <T> T read(Path file, Reading<T> reading) throws IOException {
		try (ImageInputStream input = ImageIO.createImageInputStream(file.toFile())) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) {
				throw new IIOException("the format is not known");
			}
			ImageReader reader = readers.next();
			try {
				reader.setInput(input, false, true);
				return reading.from(reader);
			}
			finally {
				reader.dispose();
			}
		}
	}

	private static Size size(ImageReader reader, int index, AffineTransform toStored) throws IOException {
		int width = reader.getWidth(index);
		int height = reader.getHeight(index);
		boolean isOnSide = toStored.getScaleX() == 0;
		return new Size(isOnSide ? height : width, isOnSide ? width : height, !toStored.isIdentity());
	}

	private static BufferedImage part(ImageReader reader, int index, View view, AffineTransform toStored)
			throws IOException {
		int width = reader.getWidth(index);
		int height = reader.getHeight(index);
		Rectangle2D part = toStored.createTransformedShape(view.region().of(1, 1)).getBounds2D();
		Rectangle source = new Rectangle2D.Double(part.getX() * width, part.getY() * height, part.getWidth() * width,
				part.getHeight() * height)
			.getBounds()
			.intersection(new Rectangle(width, height));
		double scale = view.scale(Math.max(source.width, source.height));
		// Leaves enough pixels to mix them, or thin lines of handwriting would vanish
		int step = Math.max(1, (int) (1 / scale / 2));
		ImageReadParam param = reader.getDefaultReadParam();
		param.setSourceRegion(source);
		param.setSourceSubsampling(step, step, 0, 0);
		BufferedImage read = opaque(reader.read(index, param));
		return (scale < 1) ? new ResampleOp(size(source.width * scale), size(source.height * scale),
				ResampleOp.FILTER_LANCZOS)
			.filter(read, null) : read;
	}

	private static int size(double exact) {
		return Math.max(1, (int) Math.round(exact));
	}

	/**
	 * JPEG has neither transparency nor more than 8 bits for a color.
	 */
	private static BufferedImage opaque(BufferedImage image) {
		if (image.getType() == BufferedImage.TYPE_3BYTE_BGR || image.getType() == BufferedImage.TYPE_BYTE_GRAY
				|| image.getType() == BufferedImage.TYPE_INT_RGB) {
			return image;
		}
		BufferedImage result = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_3BYTE_BGR);
		Graphics2D graphics = result.createGraphics();
		graphics.drawImage(image, 0, 0, Color.WHITE, null);
		graphics.dispose();
		return result;
	}

	private static BufferedImage turned(BufferedImage stored, AffineTransform toStored) {
		if (toStored.isIdentity()) {
			return stored;
		}
		boolean isOnSide = toStored.getScaleX() == 0;
		int width = isOnSide ? stored.getHeight() : stored.getWidth();
		int height = isOnSide ? stored.getWidth() : stored.getHeight();
		AffineTransform transform = AffineTransform.getScaleInstance(stored.getWidth(), stored.getHeight());
		transform.concatenate(toStored);
		transform.scale(1.0 / width, 1.0 / height);
		try {
			BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
			Graphics2D graphics = result.createGraphics();
			graphics.drawImage(stored, transform.createInverse(), null);
			graphics.dispose();
			return result;
		}
		catch (NoninvertibleTransformException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * @return how the camera was turned, as EXIF tells it
	 */
	private static int orientation(Path file) throws IOException {
		try {
			ExifIFD0Directory exif = ImageMetadataReader.readMetadata(file.toFile())
				.getFirstDirectoryOfType(ExifIFD0Directory.class);
			Integer orientation = (exif != null) ? exif.getInteger(ExifIFD0Directory.TAG_ORIENTATION) : null;
			return (orientation != null) ? orientation : 1;
		}
		catch (ImageProcessingException ex) {
			// Not every format has EXIF
			return 1;
		}
	}

	/**
	 * @return where a point of the picture that the person sees lies in the file. The width
	 * and the height are taken for 1
	 */
	private static AffineTransform toStored(int orientation) {
		return switch (orientation) {
			case 2 -> new AffineTransform(-1, 0, 0, 1, 1, 0);
			case 3 -> new AffineTransform(-1, 0, 0, -1, 1, 1);
			case 4 -> new AffineTransform(1, 0, 0, -1, 0, 1);
			case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
			case 6 -> new AffineTransform(0, -1, 1, 0, 0, 1);
			case 7 -> new AffineTransform(0, -1, -1, 0, 1, 1);
			case 8 -> new AffineTransform(0, 1, -1, 0, 1, 0);
			default -> new AffineTransform();
		};
	}

}

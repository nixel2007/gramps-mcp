package io.github.nixel2007.gramps.picture;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import io.github.nixel2007.gramps.api.GrampsFiles;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.view.TreeReader;
import io.github.nixel2007.gramps.view.TreeReader.Known;

import org.springframework.boot.system.ApplicationTemp;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * Shows files from the tree to the agent: as they are, unless it asks for something else.
 * Gramps Web can cut and scale pictures too, but gives them only as AVIF, which few models
 * understand.
 */
@Component
public class MediaViewer {

	private static final MediaType TIFF = MediaType.valueOf("image/tiff");

	private static final float QUALITY = 0.9f;

	private final TreeReader reader;

	private final GrampsFiles files;

	/**
	 * Only the server itself can look into it.
	 */
	private final Path folder = new ApplicationTemp().getDir("pictures").toPath();

	MediaViewer(TreeReader reader, GrampsFiles files) {
		this.reader = reader;
		this.files = files;
	}

	/**
	 * @param content in Base64
	 * @param description what is in the picture and what the original is
	 */
	public record Shown(String content, String type, String description) {
	}

	/**
	 * @param region null for the whole picture
	 * @param maxSide the longer side may not have more pixels; null for the size of the
	 * original
	 * @param page of a PDF or a TIFF, from 1; null for the first one
	 */
	public Shown view(String media, Region region, Integer maxSide, Integer page) {
		Known record = this.reader.find(media, RecordType.MEDIA);
		View view = new View((region != null) ? region : Region.WHOLE, (maxSide != null) ? maxSide : Integer.MAX_VALUE);
		try {
			Path file = Files.createTempFile(this.folder, "media", null);
			try {
				MediaType type = this.files.download(record.handle(), file).type();
				return MediaType.APPLICATION_PDF.equalsTypeAndSubtype(type)
						? shown(record, PdfFile.read(file, view, (page != null) ? page : 1), view)
						: image(record, type, file, view, page);
			}
			finally {
				Files.deleteIfExists(file);
			}
		}
		catch (IOException ex) {
			throw new IllegalStateException(record.record() + " cannot be read: " + ex.getMessage(), ex);
		}
	}

	private static Shown image(Known record, MediaType type, Path file, View view, Integer page) throws IOException {
		if (!"image".equals(type.getType())) {
			throw new IllegalArgumentException(
					record.record() + " is " + type + ". Only pictures and PDF can be shown.");
		}
		if (type.equalsTypeAndSubtype(TIFF)) {
			return shown(record, ImageFile.readPage(file, view, (page != null) ? page : 1), view);
		}
		if (page != null && page != 1) {
			throw new IllegalArgumentException(record.record() + " is a picture and has no pages.");
		}
		if (!view.isWhole() || !isWithin(file, view.maxSide())) {
			return shown(record, ImageFile.read(file, view), view);
		}
		return new Shown(Base64.getEncoder().encodeToString(Files.readAllBytes(file)),
				type.getType() + "/" + type.getSubtype(),
				record.record() + ": the original file" + ImageFile.size(file).map((size) -> ", " + size).orElse("") + ".");
	}

	private static boolean isWithin(Path file, int maxSide) throws IOException {
		return maxSide == Integer.MAX_VALUE
				|| ImageFile.size(file).filter((size) -> size.longerSide() <= maxSide).isPresent();
	}

	private static Shown shown(Known record, Picture picture, View view) throws IOException {
		BufferedImage image = picture.image();
		return new Shown(Base64.getEncoder().encodeToString(jpeg(image)), MediaType.IMAGE_JPEG_VALUE,
				record.record() + ": " + picture.source() + ". Shown is " + view.region() + ", " + image.getWidth()
						+ " × " + image.getHeight() + " pixels.");
	}

	private static byte[] jpeg(BufferedImage image) throws IOException {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		try (ByteArrayOutputStream content = new ByteArrayOutputStream();
				MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(content)) {
			ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(QUALITY);
			writer.setOutput(output);
			writer.write(null, new IIOImage(image, null, null), param);
			output.flush();
			return content.toByteArray();
		}
		finally {
			writer.dispose();
		}
	}

}

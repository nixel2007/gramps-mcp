package io.github.nixel2007.gramps.tools;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HexFormat;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ViewMediaTests extends LiveToolsTest {

	@Test
	void fileIsGivenAsItIs() throws Exception {
		byte[] scan = image("jpg", 4000, 2000);
		byte[] drawing = image("png", 300, 200);
		byte[] photo = turnedRight(image("jpg", 400, 200));
		String file = upload(MediaType.IMAGE_JPEG, scan);

		DocumentContext answer = view(file, "");
		DocumentContext turned = view(upload(MediaType.IMAGE_JPEG, photo), "");

		assertGiven(answer, "image/jpeg", scan);
		assertThat(text(answer)).contains(file).contains("4000 × 2000");
		assertGiven(view(upload(MediaType.IMAGE_PNG, drawing), ""), "image/png", drawing);
		assertGiven(turned, "image/jpeg", photo);
		assertThat(text(turned)).contains("200 × 400").contains("EXIF");
	}

	@Test
	void scanIsScaledDownOnRequest() throws Exception {
		byte[] scan = image("jpg", 4000, 2000);
		String file = upload(MediaType.IMAGE_JPEG, scan);

		DocumentContext answer = view(file, ", \"maxSide\": 1000");

		BufferedImage seen = image(answer);
		assertThat(seen.getWidth()).isEqualTo(1000);
		assertThat(seen.getHeight()).isEqualTo(500);
		assertCorners(seen, Color.RED, Color.GREEN, Color.BLUE, Color.BLACK);
		assertThat(text(answer)).contains("4000 × 2000").contains("1000 × 500");
		assertGiven(view(file, ", \"maxSide\": 4000"), "image/jpeg", scan);
		assertThat(image(view(file,
				", \"maxSide\": 250, \"region\": {\"left\": 50, \"top\": 0, \"right\": 75, \"bottom\": 50}"))
			.getWidth()).isEqualTo(250);
	}

	/**
	 * Hardly any client can show TIFF.
	 */
	@Test
	void tiffBecomesJpegOfTheSameSize() throws Exception {
		BufferedImage seen = image(view(upload(MediaType.valueOf("image/tiff"), image("tiff", 400, 200)), ""));

		assertThat(seen.getWidth()).isEqualTo(400);
		assertThat(seen.getHeight()).isEqualTo(200);
		assertCorners(seen, Color.RED, Color.GREEN, Color.BLUE, Color.BLACK);
	}

	/**
	 * Otherwise the agent would take the first page for the whole document.
	 */
	@Test
	void pageOfTiffIsShown() throws Exception {
		String file = upload(MediaType.valueOf("image/tiff"), tiff(image("png", 400, 200), image("png", 300, 600)));

		DocumentContext first = view(file, "");
		DocumentContext second = view(file, ", \"page\": 2");

		assertThat(text(first)).contains("page 1 of 2").contains("400 × 200");
		assertThat(text(second)).contains("page 2 of 2").contains("300 × 600");
		assertThat(image(second).getHeight()).isEqualTo(600);
		assertThat(error("view_media", "{\"media\": \"" + file + "\", \"page\": 3}")).contains("2 pages");
	}

	private static byte[] tiff(byte[]... pages) throws IOException {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("tiff").next();
		ByteArrayOutputStream file = new ByteArrayOutputStream();
		try (ImageOutputStream output = ImageIO.createImageOutputStream(file)) {
			writer.setOutput(output);
			writer.prepareWriteSequence(null);
			for (byte[] page : pages) {
				writer.writeToSequence(new IIOImage(ImageIO.read(new ByteArrayInputStream(page)), null, null), null);
			}
			writer.endWriteSequence();
		}
		finally {
			writer.dispose();
		}
		return file.toByteArray();
	}

	@Test
	void partOfScanIsShownLarger() throws Exception {
		String file = upload(MediaType.IMAGE_JPEG, image("jpg", 4000, 2000));

		DocumentContext answer = view(file, ", \"region\": {\"left\": 50, \"top\": 0, \"right\": 75, \"bottom\": 50}");

		BufferedImage seen = image(answer);
		assertThat(seen.getWidth()).isEqualTo(1000);
		assertThat(seen.getHeight()).isEqualTo(1000);
		assertCorners(seen, Color.GREEN, Color.GREEN, Color.GREEN, Color.GREEN);
	}

	/**
	 * A phone saves a picture as the sensor sees it and only notes how it was turned.
	 */
	@Test
	void photoIsTurnedAsThePersonSeesIt() throws Exception {
		String file = upload(MediaType.IMAGE_JPEG, turnedRight(image("jpg", 400, 200)));

		BufferedImage whole = image(view(file, ", \"maxSide\": 200"));
		BufferedImage top = image(
				view(file, ", \"region\": {\"left\": 0, \"top\": 0, \"right\": 50, \"bottom\": 50}"));

		assertThat(whole.getWidth()).isEqualTo(100);
		assertThat(whole.getHeight()).isEqualTo(200);
		assertCorners(whole, Color.BLUE, Color.RED, Color.BLACK, Color.GREEN);
		assertCorners(top, Color.BLUE, Color.BLUE, Color.BLUE, Color.BLUE);
	}

	@Test
	void pageOfPdfIsShown() throws Exception {
		String file = upload(MediaType.APPLICATION_PDF, pdf());

		DocumentContext first = view(file, "");
		DocumentContext second = view(file, ", \"page\": 2");
		DocumentContext part = view(file,
				", \"page\": 2, \"region\": {\"left\": 0, \"top\": 50, \"right\": 50, \"bottom\": 100}");

		assertThat(text(first)).contains("page 1 of 2");
		assertCorners(image(first), Color.RED, Color.RED, Color.RED, Color.RED);
		// A4 at 300 dots per inch
		assertThat(image(second).getHeight()).isBetween(3507, 3509);
		assertCorners(image(second), Color.GREEN, Color.GREEN, Color.BLUE, Color.BLUE);
		assertThat(image(view(file, ", \"maxSide\": 1000")).getHeight()).isEqualTo(1000);
		assertThat(image(part).getHeight()).isBetween(1753, 1755);
		assertCorners(image(part), Color.BLUE, Color.BLUE, Color.BLUE, Color.BLUE);
		assertThat(error("view_media", "{\"media\": \"" + file + "\", \"page\": 3}")).contains("2 pages");
	}

	/**
	 * Otherwise the agent would see an empty page and believe it.
	 */
	@Test
	void pageIsNotShownWithoutItsScan() throws Exception {
		String unknown = upload(MediaType.APPLICATION_PDF, pdfWithBrokenScan(COSName.JPX_DECODE));
		String broken = upload(MediaType.APPLICATION_PDF, pdfWithBrokenScan(COSName.DCT_DECODE));

		assertThat(error("view_media", "{\"media\": \"" + unknown + "\"}")).contains("cannot be read")
			.contains("JPEG2000");
		assertThat(error("view_media", "{\"media\": \"" + broken + "\"}")).contains("cannot be read");
	}

	private static byte[] pdfWithBrokenScan(COSName format) throws IOException {
		try (PDDocument document = new PDDocument()) {
			PDPage page = new PDPage(PDRectangle.A4);
			document.addPage(page);
			PDImageXObject scan = new PDImageXObject(document, new ByteArrayInputStream(new byte[] { 1, 2, 3 }), format,
					100, 100, 8, PDDeviceRGB.INSTANCE);
			try (PDPageContentStream content = new PDPageContentStream(document, page)) {
				content.drawImage(scan, 0, 0, 500, 700);
			}
			document.getDocumentInformation().setTitle("Scan " + System.nanoTime());
			ByteArrayOutputStream saved = new ByteArrayOutputStream();
			document.save(saved);
			return saved.toByteArray();
		}
	}

	@Test
	void webpIsShown() throws Exception {
		byte[] webp = Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");
		String file = upload(MediaType.valueOf("image/webp"), webp);

		assertGiven(view(file, ""), "image/webp", webp);
		assertThat(image(view(file, ", \"region\": {\"left\": 0, \"top\": 0, \"right\": 50, \"bottom\": 50}"))
			.getWidth()).isOne();
	}

	@Test
	void whatIsNoPictureIsRefused() throws Exception {
		String sound = upload(MediaType.valueOf("audio/mpeg"), ("sound " + System.nanoTime()).getBytes());
		String broken = upload(MediaType.IMAGE_JPEG, ("broken " + System.nanoTime()).getBytes());
		String picture = upload(MediaType.IMAGE_PNG, image("png", 301, 200));

		assertThat(error("view_media", "{\"media\": \"" + sound + "\"}")).contains("audio/mpeg");
		assertThat(error("view_media", "{\"media\": \"" + broken + "\", \"maxSide\": 100}")).contains("cannot be read");
		assertThat(error("view_media", "{\"media\": \"" + picture + "\", \"page\": 2}")).contains("no pages");
		assertThat(error("view_media", "{\"media\": \"" + picture
				+ "\", \"region\": {\"left\": 50, \"top\": 0, \"right\": 50, \"bottom\": 100}}"))
			.contains("region");
		assertThat(error("view_media", "{\"media\": \"I0044\"}")).contains("I0044");
	}

	private DocumentContext view(String file, String more) throws Exception {
		DocumentContext answer = call(this.token, "view_media", "{\"media\": \"" + file + "\"" + more + "}");
		assertThat(answer.jsonString()).contains("\"image\"");
		return answer;
	}

	private static String text(DocumentContext answer) {
		return answer.<java.util.List<String>>read("$.result.content[?(@.type == 'text')].text").getFirst();
	}

	private static java.util.Map<String, String> content(DocumentContext answer) {
		return answer.<java.util.List<java.util.Map<String, String>>>read("$.result.content[?(@.type == 'image')]")
			.getFirst();
	}

	private static void assertGiven(DocumentContext answer, String type, byte[] file) {
		assertThat(content(answer).get("mimeType")).isEqualTo(type);
		assertThat(Base64.getDecoder().decode(content(answer).get("data"))).isEqualTo(file);
	}

	private static BufferedImage image(DocumentContext answer) throws IOException {
		java.util.Map<String, String> content = content(answer);
		assertThat(content.get("mimeType")).isEqualTo("image/jpeg");
		return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(content.get("data"))));
	}

	private String upload(MediaType type, byte[] content) throws Exception {
		String address = change("create_upload_link", "{\"description\": \"Скан\"}").read("$.address");
		String answer = this.mvc.perform(put(address).contentType(type).content(content))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		return JsonPath.read(answer, "$.record");
	}

	/**
	 * Four parts: red and green above, blue and black below. The noise makes each file
	 * different, because Gramps Web does not take the same one twice.
	 */
	private static byte[] image(String format, int width, int height) throws IOException {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = image.createGraphics();
		Color[] colors = { Color.RED, Color.GREEN, Color.BLUE, Color.BLACK };
		for (int i = 0; i < colors.length; i++) {
			graphics.setColor(colors[i]);
			graphics.fillRect((i % 2) * width / 2, (i / 2) * height / 2, width / 2, height / 2);
		}
		graphics.setColor(new Color((int) (System.nanoTime() & 0xffffff)));
		graphics.fillRect(width / 4, height / 4, 8, 8);
		graphics.dispose();
		ByteArrayOutputStream file = new ByteArrayOutputStream();
		ImageIO.write(image, format, file);
		return file.toByteArray();
	}

	/**
	 * Adds the note that the picture has to be turned to the right.
	 */
	private static byte[] turnedRight(byte[] jpeg) {
		byte[] note = HexFormat.of()
			.parseHex("ffe10022" + "457869660000" + "4d4d002a00000008" + "0001" + "011200030000000100060000" + "00000000");
		byte[] turned = new byte[jpeg.length + note.length];
		System.arraycopy(jpeg, 0, turned, 0, 2);
		System.arraycopy(note, 0, turned, 2, note.length);
		System.arraycopy(jpeg, 2, turned, 2 + note.length, jpeg.length - 2);
		return turned;
	}

	/**
	 * The first page is red, the second is green above and blue below.
	 */
	private static byte[] pdf() throws IOException {
		try (PDDocument document = new PDDocument()) {
			page(document, Color.RED, Color.RED);
			page(document, Color.GREEN, Color.BLUE);
			document.getDocumentInformation().setTitle("Scan " + System.nanoTime());
			ByteArrayOutputStream file = new ByteArrayOutputStream();
			document.save(file);
			return file.toByteArray();
		}
	}

	private static void page(PDDocument document, Color above, Color below) throws IOException {
		PDPage page = new PDPage(PDRectangle.A4);
		document.addPage(page);
		float width = PDRectangle.A4.getWidth();
		float height = PDRectangle.A4.getHeight();
		try (PDPageContentStream content = new PDPageContentStream(document, page)) {
			content.setNonStrokingColor(above);
			content.addRect(0, height / 2, width, height / 2);
			content.fill();
			content.setNonStrokingColor(below);
			content.addRect(0, 0, width, height / 2);
			content.fill();
		}
	}

	private static void assertCorners(BufferedImage image, Color... expected) {
		int right = image.getWidth() * 9 / 10;
		int bottom = image.getHeight() * 9 / 10;
		int near = 10;
		assertColor(image.getRGB(near, near), expected[0]);
		assertColor(image.getRGB(right, near), expected[1]);
		assertColor(image.getRGB(near, bottom), expected[2]);
		assertColor(image.getRGB(right, bottom), expected[3]);
	}

	private static void assertColor(int actual, Color expected) {
		Color color = new Color(actual);
		assertThat(Math.abs(color.getRed() - expected.getRed()) + Math.abs(color.getGreen() - expected.getGreen())
				+ Math.abs(color.getBlue() - expected.getBlue()))
			.as("%s instead of %s", color, expected)
			.isLessThan(40);
	}

}

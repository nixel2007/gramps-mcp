package io.github.nixel2007.gramps.picture;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.contentstream.operator.OperatorName;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.filter.MissingImageReaderException;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.PageDrawer;
import org.apache.pdfbox.rendering.PageDrawerParameters;

/**
 * Draws a page of a PDF.
 */
final class PdfFile {

	/**
	 * A page has no pixels of its own, so it is drawn with 300 dots per inch, as scans usually
	 * are. PDF counts 72 points in an inch.
	 */
	private static final double SCALE = 300.0 / 72;

	private PdfFile() {
	}

	private static int pixels(double exact) {
		return Math.max(1, (int) Math.round(exact));
	}

	/**
	 * @param number from 1
	 */
	static Picture read(Path file, View view, int number) throws IOException {
		try (PDDocument document = Loader.loadPDF(file.toFile(), IOUtils.createTempFileOnlyStreamCache())) {
			int pages = document.getNumberOfPages();
			Picture.requirePage(number, pages);
			return new Picture(drawn(document, number - 1, view), "page " + number + " of " + pages);
		}
	}

	private static BufferedImage drawn(PDDocument document, int index, View view) throws IOException {
		Region region = view.region();
		PDPage page = document.getPage(index);
		PDRectangle box = page.getCropBox();
		boolean isOnSide = page.getRotation() % 180 != 0;
		Rectangle2D part = isOnSide ? region.of(box.getHeight(), box.getWidth())
				: region.of(box.getWidth(), box.getHeight());
		double scale = SCALE * view.scale(Math.max(part.getWidth(), part.getHeight()) * SCALE);
		BufferedImage image = new BufferedImage(pixels(part.getWidth() * scale), pixels(part.getHeight() * scale),
				BufferedImage.TYPE_3BYTE_BGR);
		Graphics2D graphics = image.createGraphics();
		try {
			graphics.setBackground(Color.WHITE);
			graphics.clearRect(0, 0, image.getWidth(), image.getHeight());
			graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			graphics.translate(-part.getX() * scale, -part.getY() * scale);
			PDFRenderer renderer = new StrictRenderer(document);
			// A scan inside a PDF may be as large as one outside
			renderer.setSubsamplingAllowed(true);
			renderer.renderPageToGraphics(index, graphics, (float) scale);
		}
		finally {
			graphics.dispose();
		}
		return image;
	}

	/**
	 * PDFBox leaves out a scan it cannot unpack and only logs it. The agent would take the
	 * page for an empty one.
	 */
	private static final class StrictRenderer extends PDFRenderer {

		private static final Set<String> DRAWS_IMAGE = Set.of(OperatorName.DRAW_OBJECT,
				OperatorName.BEGIN_INLINE_IMAGE);

		private StrictRenderer(PDDocument document) {
			super(document);
		}

		@Override
		protected PageDrawer createPageDrawer(PageDrawerParameters parameters) throws IOException {
			return new PageDrawer(parameters) {

				@Override
				protected void operatorException(Operator operator, List<COSBase> operands, IOException ex)
						throws IOException {
					if (ex instanceof MissingImageReaderException || DRAWS_IMAGE.contains(operator.getName())) {
						throw ex;
					}
					super.operatorException(operator, operands, ex);
				}

			};
		}

	}

}

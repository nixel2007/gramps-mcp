package io.github.nixel2007.gramps.tools;

import java.util.List;

import io.github.nixel2007.gramps.api.Draft;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.config.AppProperties;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.DateText;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.picture.MediaViewer;
import io.github.nixel2007.gramps.picture.Region;
import io.github.nixel2007.gramps.transfer.DownloadLinks;
import io.github.nixel2007.gramps.transfer.SingleUseLinks;
import io.github.nixel2007.gramps.transfer.UploadLinks;
import io.github.nixel2007.gramps.view.TreeReader;
import io.github.nixel2007.gramps.view.TreeReader.Known;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ImageContent;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Scans, photos and other files.
 */
@Component
class FileTools {

	private static final String VALID_FOR = SingleUseLinks.LIFETIME.toMinutes() + " minutes, for one file";

	private final TreeEditor editor;

	private final TreeReader reader;

	private final UploadLinks uploads;

	private final DownloadLinks downloads;

	private final String publicUrl;

	private final MediaViewer viewer;

	FileTools(TreeEditor editor, TreeReader reader, UploadLinks uploads, DownloadLinks downloads, MediaViewer viewer,
			AppProperties properties) {
		this.editor = editor;
		this.reader = reader;
		this.uploads = uploads;
		this.downloads = downloads;
		this.viewer = viewer;
		this.publicUrl = properties.publicUrl();
	}

	@McpTool(name = "view_media", title = "Look at a media file", description = """
			Shows you a scan, a photo or a page of a PDF from the tree as an image in the answer.

			Use it to see the picture yourself, for example to read a record or to check a transcription. It needs no \
			shell. Use create_download_link instead if you need the file itself (to save, convert or send it \
			elsewhere), for audio and video, and for a file that is too large to look at here.

			How to look:
			- Without region and maxSide you get the original file, whatever its size.
			- Many models see fewer pixels than a whole scan has. To read handwriting, look at the page first and \
			then at its parts with region: they come in the resolution of the original.
			- If your client refuses the answer as too large, set maxSide or ask for a smaller region.

			Limits:
			- Only pictures and PDF, one page of a PDF or a TIFF at a time. The answer tells how many there are. A page \
			of a PDF is drawn with 300 dots per inch.
			- TIFF, pages of a PDF, and everything with region or a smaller maxSide come as JPEG, slightly \
			compressed.
			- Rare formats, such as HEIC, come only as they are, and your client may not show them.
			- A PDF with scans in JPEG2000 is refused. Download it.""",
			annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	CallToolResult viewMedia(
			@McpToolParam(description = "ID and description of the file, e.g. O0000 scanned birth record",
					required = true) String media,
			@McpToolParam(description = "Part of the picture, in percent of its width and height. The whole picture "
					+ "without it", required = false) Region region,
			@McpToolParam(description = "Scales the picture down, so that its longer side has no more pixels than "
					+ "this. The size of the original without it", required = false) Integer maxSide,
			@McpToolParam(description = "Page of a PDF or a TIFF, from 1. The first one without it",
					required = false) Integer page) {
		MediaViewer.Shown shown = this.viewer.view(media, region, maxSide, page);
		return CallToolResult.builder()
			.addTextContent(shown.description())
			.addContent(ImageContent.builder(shown.content(), shown.type()).build())
			.build();
	}

	/**
	 * @param command saves the file with curl and prints its name
	 */
	record DownloadLinkView(String address, String command, String validFor) {
	}

	@McpTool(generateOutputSchema = true, name = "create_download_link", title = "Create a link to download a file",
			description = """
					Gives a link to the original of any file in the tree: a scan, photo, PDF, audio or video.

					Use it if you have a shell and need the file itself: to save, convert or send it elsewhere, or to \
					work on a large scan with your own tools. Run the command from the answer in an empty folder: it \
					prints the name of the saved file and does not overwrite others. You can also give the link to the person, who opens it in a browser. Use view_media instead if you only want to see a \
					picture, or if you have no shell or it cannot reach this server.

					Limits:
					- You do not see the file by this alone: open what you have saved.
					- You get the whole file, without cutting or scaling.
					- The link works for one download within 15 minutes. If the download breaks off, the same link \
					works again.
					- Whoever has the link gets the file without signing in, so do not publish it.
					- The server has one minute to take the file from Gramps Web. A very large file may not make it.""",
			annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = false,
					openWorldHint = false))
	DownloadLinkView createDownloadLink(
			@McpToolParam(description = "ID and description of the file, e.g. O0000 scanned birth record",
					required = true) String media) {
		String address = this.publicUrl + "/download/"
				+ this.downloads.create(this.reader.find(media, RecordType.MEDIA));
		return new DownloadLinkView(address, "curl -fOJ --remove-on-error -w '%{filename_effective}\\n' " + address, VALID_FOR);
	}

	/**
	 * @param command sends the file with curl
	 */
	record UploadLinkView(String address, String command, String validFor) {
	}

	@McpTool(generateOutputSchema = true, name = "create_upload_link", title = "Create a link to upload a file",
			description = "Gives a link that takes one scan, photo, PDF, audio or video without signing in. Send the "
					+ "file there from the shell with the command from the answer, with its real type in "
					+ "Content-Type. The answer to the upload names the new record. Nothing appears in the tree until "
					+ "the file is sent.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false))
	UploadLinkView createUploadLink(
			@McpToolParam(description = "What the file is, for example the archive reference and the people in it. "
					+ "This is the name of the record", required = true) String description,
			@McpToolParam(description = "Date of the document or the photo " + DateText.FORMAT,
					required = false) String date,
			@McpToolParam(description = "IDs and names of the records to attach the file to",
					required = false) List<String> attachTo) {
		List<Known> owners = this.editor.find(attachTo);
		Known file = new Known(RecordType.MEDIA, null, null, "The file");
		owners.forEach((owner) -> TreeEditor.requireAttachable(file, owner));
		String address = this.publicUrl + "/upload/" + this.uploads
			.create(new UploadLinks.Upload(description.strip(), DateText.parse((date != null) ? date : ""), owners));
		return new UploadLinkView(address, "curl -T scan.jpg -H 'Content-Type: image/jpeg' " + address, VALID_FOR);
	}

	@McpTool(generateOutputSchema = true, name = "edit_media", title = "Edit a media file",
			description = "Changes the description or the date of a scan, a photo or another file. The file itself "
					+ "stays.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView editMedia(
			@McpToolParam(description = "ID and description of the file, e.g. O0000 scanned birth record",
					required = true) String file,
			@McpToolParam(description = "New description", required = false) String description,
			@McpToolParam(description = "New date " + DateText.FORMAT + ". An empty text clears it",
					required = false) String date) {
		Draft.Date newDate = (date != null) ? DateText.parse(date) : null;
		return this.editor.change(this.editor.find(file, RecordType.MEDIA), Draft.Media.class, null, (draft) -> {
			if (StringUtils.hasText(description)) {
				draft.desc = description.strip();
			}
			draft.date = (newDate != null) ? newDate : draft.date;
		});
	}

}

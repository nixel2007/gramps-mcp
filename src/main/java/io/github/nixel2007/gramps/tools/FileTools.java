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
import io.github.nixel2007.gramps.upload.UploadLinks;
import io.github.nixel2007.gramps.view.TreeReader.Known;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ImageContent;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Scans, photos and other files.
 */
@Component
class FileTools {

	private final TreeEditor editor;

	private final UploadLinks links;

	private final String publicUrl;

	private final MediaViewer viewer;

	FileTools(TreeEditor editor, UploadLinks links, MediaViewer viewer, AppProperties properties) {
		this.editor = editor;
		this.links = links;
		this.viewer = viewer;
		this.publicUrl = properties.publicUrl();
	}

	@McpTool(name = "view_media", title = "Look at a media file",
			description = "Shows a scan, a photo or a page of a PDF from the tree, the file as it is. If it is too "
					+ "large for you or your client, limit its size with maxSide. To read handwriting, ask for a part "
					+ "of it with region: many models see fewer pixels than a whole scan has.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	CallToolResult viewMedia(
			@McpToolParam(description = "ID and description of the file, e.g. O0000 scanned birth record",
					required = true) String media,
			@McpToolParam(description = "Part of the picture, in percent of its width and height. The whole picture "
					+ "without it", required = false) Region region,
			@McpToolParam(description = "Scales the picture down, so that its longer side has no more pixels than "
					+ "this. The size of the original without it", required = false) Integer maxSide,
			@McpToolParam(description = "Page of a PDF, from 1. The first one without it",
					required = false) Integer page) {
		MediaViewer.Shown shown = this.viewer.view(media, region, maxSide, page);
		return CallToolResult.builder()
			.addTextContent(shown.description())
			.addContent(ImageContent.builder(shown.content(), shown.type()).build())
			.build();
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
		String key = this.links.create(SecurityContextHolder.getContext().getAuthentication(), description.strip(),
				DateText.parse((date != null) ? date : ""), owners);
		String address = this.publicUrl + "/upload/" + key;
		return new UploadLinkView(address, "curl -T scan.jpg -H 'Content-Type: image/jpeg' " + address,
				UploadLinks.LIFETIME.toMinutes() + " minutes, for one file");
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

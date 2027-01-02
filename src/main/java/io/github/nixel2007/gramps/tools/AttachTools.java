package io.github.nixel2007.gramps.tools;

import java.util.List;
import java.util.Map;

import io.github.nixel2007.gramps.api.Draft;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.Kinds;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.view.TreeReader.Known;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Notes, and everything else that can hang on records of different kinds.
 */
@Component
class AttachTools {

	private static final String RECORD = "ID and name of the record, e.g. I0044 Lewis Garner";

	/**
	 * Gramps has a list of kinds of attributes for each kind of record that has them.
	 */
	private static final Map<RecordType, String> ATTRIBUTES = Map.of(RecordType.PERSON, "person_attribute_types",
			RecordType.FAMILY, "family_attribute_types", RecordType.EVENT, "event_attribute_types", RecordType.SOURCE,
			"source_attribute_types", RecordType.CITATION, "source_attribute_types", RecordType.MEDIA,
			"media_attribute_types");

	private final TreeEditor editor;

	AttachTools(TreeEditor editor) {
		this.editor = editor;
	}

	@McpTool(generateOutputSchema = true, name = "add_note", title = "Write a note",
			description = "Creates a note and attaches it to records.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView addNote(@McpToolParam(description = "Text of the note", required = true) String text,
			@McpToolParam(description = "General by default, or Research, Transcript, Source text, To Do, Person Note "
					+ "and other kinds that the tree has", required = false) String type,
			@McpToolParam(description = "IDs and names of the records to attach it to",
					required = false) List<String> attachTo) {
		Kinds kinds = this.editor.kinds();
		Draft.Note note = TreeEditor.draft(RecordType.NOTE, new Draft.Note());
		note.type = kinds.of("note_types", StringUtils.hasText(type) ? type : "General");
		note.text = new Draft.Text();
		note.text.string = text;
		return this.editor.createAttached(RecordType.NOTE, note, kinds, attachTo);
	}

	@McpTool(generateOutputSchema = true, name = "edit_note", title = "Edit a note",
			description = "Replaces the text or the kind of a note. Read the whole note with get_record first. Bold "
					+ "type, links and the like are lost when the text changes.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView editNote(@McpToolParam(description = "ID of the note, e.g. N0003", required = true) String note,
			@McpToolParam(description = "The whole new text", required = false) String text,
			@McpToolParam(description = "New kind", required = false) String type) {
		Kinds kinds = this.editor.kinds();
		return this.editor.change(this.editor.find(note, RecordType.NOTE), Draft.Note.class, kinds, (draft) -> {
			if (StringUtils.hasText(text) && !text.equals(draft.text.string)) {
				// The marks are bound to positions in the old text and stay right only if it goes on
				draft.text.tags = text.startsWith(draft.text.string) ? draft.text.tags : List.of();
				draft.text.string = text;
			}
			if (StringUtils.hasText(type)) {
				draft.type = kinds.of("note_types", type);
			}
		});
	}

	@McpTool(generateOutputSchema = true, name = "attach", title = "Attach records to a record",
			description = "Attaches citations, notes and media files that are already in the tree to a record. Attaches "
					+ "an event of somebody else to a person too, for example to a witness.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView attach(@McpToolParam(description = RECORD, required = true) String record,
			@McpToolParam(description = "IDs and names of what to attach, e.g. C0974 Census 1880, page 3",
					required = true) List<String> items,
			@McpToolParam(description = "Role of the person in the events: Witness, Godparent, Clergy, Informant and "
					+ "others. Primary by default", required = false) String role) {
		Known owner = this.editor.find(record, null);
		List<Known> found = this.editor.find(items);
		found.forEach((item) -> TreeEditor.requireAttachable(item, owner));
		Kinds kinds = StringUtils.hasText(role) ? this.editor.kinds() : null;
		String knownRole = (kinds != null) ? kinds.of("event_role_types", role) : null;
		return this.editor.change(owner, kinds,
				(draft) -> found.forEach((item) -> TreeEditor.attach(draft, item, knownRole)));
	}

	@McpTool(generateOutputSchema = true, name = "detach", title = "Detach records from a record",
			description = "Detaches citations, notes, media files or events from a record. They stay in the tree.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView detach(@McpToolParam(description = RECORD, required = true) String record,
			@McpToolParam(description = "IDs and names of what to detach", required = true) List<String> items) {
		Known owner = this.editor.find(record, null);
		List<Known> found = this.editor.find(items);
		found.forEach((item) -> TreeEditor.requireAttachable(item, owner));
		return this.editor.change(owner, (draft) -> found.forEach((item) -> TreeEditor.detach(draft, item)));
	}

	@McpTool(generateOutputSchema = true, name = "set_attribute", title = "Set an attribute",
			description = "Sets an attribute of a person, a family, an event, a source, a citation or a media file, for "
					+ "example Occupation or Nickname. Replaces the one of the same kind.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView setAttribute(@McpToolParam(description = RECORD, required = true) String record,
			@McpToolParam(description = "Kind of the attribute", required = true) String type,
			@McpToolParam(description = "Value. An empty text deletes the attribute. Left out is the same as empty",
					required = false) String value) {
		Known owner = this.editor.find(record, null);
		String list = ATTRIBUTES.get(owner.type());
		if (list == null) {
			throw new IllegalArgumentException(
					owner.record() + " cannot have attributes: it is " + owner.type().withArticle() + ".");
		}
		Kinds kinds = this.editor.kinds();
		return this.editor.change(owner, kinds, (draft) -> setAttribute(draft, type, value, kinds, list));
	}

	private static void setAttribute(Draft draft, String type, String value, Kinds kinds, String list) {
		List<Draft.Attribute> same = draft.attributeList.stream()
			.filter((attribute) -> type.strip().equalsIgnoreCase(attribute.type))
			.toList();
		if (!StringUtils.hasText(value)) {
			if (same.isEmpty()) {
				throw new IllegalArgumentException("There is no attribute " + type + ".");
			}
			draft.attributeList.removeAll(same);
		}
		else if (same.size() > 1) {
			throw new IllegalArgumentException("The record has several attributes " + type
					+ ". Delete them with an empty value first, or change the one you need in Gramps Web.");
		}
		else if (same.size() == 1) {
			same.getFirst().value = value;
		}
		else {
			Draft.Attribute attribute = new Draft.Attribute();
			attribute.type = kinds.of(list, type);
			attribute.value = value;
			draft.attributeList.add(attribute);
		}
	}

	@McpTool(generateOutputSchema = true, name = "add_link", title = "Add a web link",
			description = "Adds a link to a web page to a person, a place or a repository. For other records put it "
					+ "into a note or a citation.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView addLink(@McpToolParam(description = RECORD, required = true) String record,
			@McpToolParam(description = "Address, e.g. https://example.com", required = true) String address,
			@McpToolParam(description = "What is there", required = false) String description) {
		return this.editor.change(withLinks(record), (draft) -> {
			if (draft.urls.stream().noneMatch((link) -> address.strip().equals(link.path))) {
				draft.urls.add(link(address, description));
			}
		});
	}

	@McpTool(generateOutputSchema = true, name = "delete_link", title = "Delete a web link",
			description = "Deletes a link to a web page from a person, a place or a repository.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView deleteLink(@McpToolParam(description = RECORD, required = true) String record,
			@McpToolParam(description = "Address as it is in the record", required = true) String address) {
		return this.editor.change(withLinks(record), (draft) -> {
			if (!draft.urls.removeIf((link) -> address.strip().equals(link.path))) {
				throw new IllegalArgumentException("The record has no link to " + address + ".");
			}
		});
	}

	private Known withLinks(String record) {
		Known owner = this.editor.find(record, null);
		if (owner.type() != RecordType.PERSON && owner.type() != RecordType.PLACE
				&& owner.type() != RecordType.REPOSITORY) {
			throw new IllegalArgumentException("Only people, places and repositories have links.");
		}
		return owner;
	}

	static Draft.Link link(String address, String description) {
		Draft.Link link = new Draft.Link();
		link.type = "Web Home";
		link.path = address.strip();
		link.desc = (description != null) ? description : "";
		return link;
	}

}

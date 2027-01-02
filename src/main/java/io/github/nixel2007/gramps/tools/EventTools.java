package io.github.nixel2007.gramps.tools;

import java.util.List;

import io.github.nixel2007.gramps.api.Draft;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.DateText;
import io.github.nixel2007.gramps.edit.EventInput;
import io.github.nixel2007.gramps.edit.Kinds;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.view.TreeReader.Known;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
class EventTools {

	private final TreeEditor editor;

	EventTools(TreeEditor editor) {
		this.editor = editor;
	}

	@McpTool(generateOutputSchema = true, name = "add_event", title = "Add an event",
			description = "Creates an event of a person or a family. To add somebody to an event that the tree already "
					+ "has, for example a witness, use attach.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView addEvent(
			@McpToolParam(description = "ID and name of the person or the family, e.g. I0044 Lewis Garner",
					required = true) String record,
			@McpToolParam(description = "The event", required = true) EventInput event) {
		Known owner = this.editor.find(record, null);
		if (owner.type() != RecordType.PERSON && owner.type() != RecordType.FAMILY) {
			throw new IllegalArgumentException("Only people and families have events.");
		}
		Kinds kinds = this.editor.kinds();
		List<Draft.Event> events = this.editor.events(List.of(event), kinds);
		return this.editor.changeWith(owner, events, kinds, (draft) -> TreeEditor.addEvents(draft, events));
	}

	@McpTool(generateOutputSchema = true, name = "edit_event", title = "Edit an event",
			description = "Changes an event for everybody who takes part in it. What is left out stays as it is, and "
					+ "an empty text clears the field.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView editEvent(
			@McpToolParam(description = "ID and kind of the event, e.g. E1656 Birth", required = true) String event,
			@McpToolParam(description = "New kind, e.g. Baptism", required = false) String type,
			@McpToolParam(description = "New date " + DateText.FORMAT, required = false) String date,
			@McpToolParam(description = "ID and name of the new place", required = false) String place,
			@McpToolParam(description = "New description", required = false) String description) {
		Known known = this.editor.find(event, RecordType.EVENT);
		Kinds kinds = this.editor.kinds();
		Draft.Date newDate = (date != null) ? DateText.parse(date) : null;
		String newPlace = (place != null) ? this.editor.handle(place, RecordType.PLACE) : null;
		return this.editor.change(known, Draft.Event.class, kinds, (draft) -> {
			if (StringUtils.hasText(type)) {
				draft.type = kinds.of("event_types", type);
			}
			draft.date = (newDate != null) ? newDate : draft.date;
			draft.place = (newPlace != null) ? newPlace : draft.place;
			draft.description = (description != null) ? description : draft.description;
		});
	}

}

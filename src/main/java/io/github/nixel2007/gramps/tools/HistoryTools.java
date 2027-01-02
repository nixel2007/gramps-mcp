package io.github.nixel2007.gramps.tools;

import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.history.HistoryView;
import io.github.nixel2007.gramps.history.TreeHistory;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
class HistoryTools {

	private final TreeHistory history;

	HistoryTools(TreeHistory history) {
		this.history = history;
	}

	@McpTool(generateOutputSchema = true, name = "get_history", title = "Read the history",
			description = "Tells who has changed the tree, when, and what the records held before and after. Gives 10 "
					+ "edits a page, the latest first. Includes edits made in Gramps Web itself.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	HistoryView getHistory(
			@McpToolParam(description = "ID and name of a record, to see only its own history. The whole tree without "
					+ "it; look there for a record that is deleted", required = false) String record,
			@McpToolParam(description = "Page number, from 1", required = false) Integer page) {
		return this.history.read(record, (page != null) ? page : 1);
	}

	@McpTool(generateOutputSchema = true, name = "undo_edit", title = "Undo an edit",
			description = "Takes one edit back, whoever has made it: a change, a new record, a deletion or a merge. If "
					+ "the records have changed since, nothing is undone. The undo is an edit too and can be undone. A "
					+ "link that somebody else adds at the same moment is not noticed.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView undoEdit(@McpToolParam(description = "Number of the edit from get_history",
			required = true) Integer edit) {
		return this.history.undo(edit);
	}

}

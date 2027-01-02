package io.github.nixel2007.gramps.tools;

import java.util.List;

import io.github.nixel2007.gramps.cleanup.DuplicateFinder;
import io.github.nixel2007.gramps.cleanup.DuplicatesView;
import io.github.nixel2007.gramps.cleanup.TreeCleaner;
import io.github.nixel2007.gramps.edit.ChangeView;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/**
 * Deletes what is not needed and puts duplicates together.
 */
@Component
class CleanupTools {

	private final TreeCleaner cleaner;

	private final DuplicateFinder duplicates;

	CleanupTools(TreeCleaner cleaner, DuplicateFinder duplicates) {
		this.cleaner = cleaner;
		this.duplicates = duplicates;
	}

	@McpTool(generateOutputSchema = true, name = "delete_records", title = "Delete records",
			description = "Deletes records of any kinds from the tree. If others link to them, nothing is deleted and "
					+ "the answer names those others, but a link that somebody else adds at the same moment is not "
					+ "noticed. Names in unused what was attached only to the deleted records: it "
					+ "stays in the tree. For a record that is there twice use merge_records.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView deleteRecords(
			@McpToolParam(description = "IDs and names of the records, up to 50, e.g. E1656 Birth",
					required = true) List<String> records,
			@McpToolParam(description = "true deletes them even if other records link to them, together with those "
					+ "links. A person or a family always has such links to relatives. False by default",
					required = false) Boolean evenIfUsed) {
		return this.cleaner.delete(records, Boolean.TRUE.equals(evenIfUsed));
	}

	@McpTool(generateOutputSchema = true, name = "merge_records", title = "Merge duplicates",
			description = "Puts two records of the same person, family, event, place, source or another kind together. "
					+ "Everything that the duplicate has and everything that links to it goes to the record that "
					+ "stays, and the duplicate is deleted. The record that stays keeps its own fields. Families of "
					+ "merged people with the same spouse are merged too. undo_edit takes the whole merge back.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView mergeRecords(
			@McpToolParam(description = "ID and name of the record that stays, e.g. I0044 Lewis Garner",
					required = true) String keep,
			@McpToolParam(description = "ID and name of the duplicate", required = true) String duplicate) {
		return this.cleaner.merge(keep, duplicate);
	}

	@McpTool(generateOutputSchema = true, name = "find_duplicates", title = "Find duplicates",
			description = "Finds people who may be in the tree twice: with the same or a similar name and with dates "
					+ "or parents that agree. Gives 20 pairs a page, the most likely first. Compare both with "
					+ "get_person before merging them.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	DuplicatesView findDuplicates(
			@McpToolParam(description = "ID and name of a person whose duplicates to find, even if nothing but the "
					+ "name agrees. The whole tree without it", required = false) String person,
			@McpToolParam(description = "Page number, from 1", required = false) Integer page) {
		return this.duplicates.find(person, (page != null) ? page : 1);
	}

}

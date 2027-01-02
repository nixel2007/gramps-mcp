package io.github.nixel2007.gramps.tools;

import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.view.FamilyView;
import io.github.nixel2007.gramps.view.PersonView;
import io.github.nixel2007.gramps.view.RecordView;
import io.github.nixel2007.gramps.view.SearchView;
import io.github.nixel2007.gramps.view.TreeReader;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
class ReadTools {

	private final TreeReader tree;

	ReadTools(TreeReader tree) {
		this.tree = tree;
	}

	@McpTool(generateOutputSchema = true, name = "search_tree", title = "Search the tree",
			description = "Finds records by words in them: people by name, places, sources, notes by their text and so "
					+ "on. Every result is an ID with the name of the record; pass it on as it is. Gives 20 results a "
					+ "page, the best first.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	SearchView search(
			@McpToolParam(description = "Words to find. * at the end of a word stands for any ending, e.g. Garn*",
					required = true) String query,
			@McpToolParam(description = "Only records of this kind. All kinds without it",
					required = false) RecordType type,
			@McpToolParam(description = "Page number, from 1", required = false) Integer page) {
		return this.tree.search(query, type, (page != null) ? page : 1);
	}

	@McpTool(generateOutputSchema = true, name = "get_person", title = "Read a person",
			description = "Reads a person: names, events with dates, places and sources, parents, siblings, spouses, "
					+ "children, notes and files. Notes are cut; read the whole text with get_record.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	PersonView getPerson(@McpToolParam(description = "ID and name as other tools give them, e.g. I0044 Lewis Garner. "
			+ "The name may be left out, but then nobody notices a wrong ID", required = true) String person) {
		return this.tree.person(person);
	}

	@McpTool(generateOutputSchema = true, name = "get_family", title = "Read a family",
			description = "Reads a family: both parents, children, the marriage and other events, sources, notes and "
					+ "files.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	FamilyView getFamily(@McpToolParam(description = "ID and name as other tools give them, e.g. F0017 Lewis Garner & "
			+ "Luella Martel. The name may be left out", required = true) String family) {
		return this.tree.family(family);
	}

	@McpTool(generateOutputSchema = true, name = "get_record", title = "Read a record",
			description = "Reads an event, a place, a source, a citation, a repository, a note with its whole text, or "
					+ "a description of a media file, and lists the records that use it. For people and families there "
					+ "are get_person and get_family.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
					openWorldHint = false))
	RecordView getRecord(
			@McpToolParam(description = "ID, alone or with the name, e.g. E1656 Birth", required = true) String record,
			@McpToolParam(description = "Kind of the record. Needed only if the IDs of the tree have their own format "
					+ "and not the usual letter with digits", required = false) RecordType type,
			@McpToolParam(description = "Page of usedIn, from 1. There are 50 records on a page, and usedInTotal tells "
					+ "how many there are", required = false) Integer usedInPage) {
		return this.tree.record(record, type, (usedInPage != null) ? usedInPage : 1);
	}

}

package io.github.nixel2007.gramps.tools;

import java.util.List;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.Draft;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.DateText;
import io.github.nixel2007.gramps.edit.Kinds;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.view.TreeReader.Known;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * A repository keeps sources, and a citation points to a page of a source.
 */
@Component
class SourceTools {

	private static final String PAGE = "Where in the source: volume, page, entry, image number or link";

	private final TreeEditor editor;

	SourceTools(TreeEditor editor) {
		this.editor = editor;
	}

	/**
	 * In the order of the numbers by which Gramps keeps them.
	 */
	enum Confidence {

		VERY_LOW, LOW, NORMAL, HIGH, VERY_HIGH

	}

	@McpTool(generateOutputSchema = true, name = "create_repository", title = "Create a repository",
			description = "Creates an archive, a library, a website or another place where sources are kept.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView createRepository(@McpToolParam(description = "Name", required = true) String name,
			@McpToolParam(description = "Archive, Library, Web site, Church, Cemetery, Collection or another kind",
					required = true) String type,
			@McpToolParam(description = "Address of its website", required = false) String link) {
		Kinds kinds = this.editor.kinds();
		Draft.Repository repository = TreeEditor.draft(RecordType.REPOSITORY, new Draft.Repository());
		repository.name = name.strip();
		repository.type = kinds.of("repository_types", type);
		repository.urls = StringUtils.hasText(link) ? List.of(AttachTools.link(link, "")) : List.of();
		return this.editor.create(RecordType.REPOSITORY, List.of(repository), kinds, List.of(), (draft, handle) -> {
		});
	}

	@McpTool(generateOutputSchema = true, name = "edit_repository", title = "Edit a repository",
			description = "Changes the name or the kind of a repository. What is left out stays as it is.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView editRepository(
			@McpToolParam(description = "ID and name of the repository, e.g. R0000 Public Library",
					required = true) String repository,
			@McpToolParam(description = "New name", required = false) String name,
			@McpToolParam(description = "New kind", required = false) String type) {
		Kinds kinds = this.editor.kinds();
		return this.editor.change(this.editor.find(repository, RecordType.REPOSITORY), Draft.Repository.class, kinds,
				(draft) -> {
					if (StringUtils.hasText(name)) {
						draft.name = name.strip();
					}
					if (StringUtils.hasText(type)) {
						draft.type = kinds.of("repository_types", type);
					}
				});
	}

	@McpTool(generateOutputSchema = true, name = "create_source", title = "Create a source",
			description = "Creates a source: a book, an archive file, a website. Look for it with search_tree first: a "
					+ "source is one record, and every page of it is a citation.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView createSource(@McpToolParam(description = "Title", required = true) String title,
			@McpToolParam(description = "Author", required = false) String author,
			@McpToolParam(description = "When and where it was published", required = false) String publication,
			@McpToolParam(description = "ID and name of the repository that keeps it",
					required = false) String repository,
			@McpToolParam(description = "Call number in the repository", required = false) String callNumber) {
		Draft.Source source = TreeEditor.draft(RecordType.SOURCE, new Draft.Source());
		source.title = title.strip();
		source.author = author;
		source.pubinfo = publication;
		source.reporefList = Stream.ofNullable(keptIn(repository, callNumber)).toList();
		return this.editor.create(RecordType.SOURCE, List.of(source), null, List.of(), (draft, handle) -> {
		});
	}

	/**
	 * @return null if no repository is given
	 */
	private Draft.RepositoryRef keptIn(String repository, String callNumber) {
		if (!StringUtils.hasText(repository)) {
			if (callNumber != null) {
				throw new IllegalArgumentException("A call number needs the repository where it is valid.");
			}
			return null;
		}
		Draft.RepositoryRef ref = new Draft.RepositoryRef();
		ref.ref = this.editor.find(repository, RecordType.REPOSITORY).handle();
		ref.callNumber = (callNumber != null) ? callNumber : "";
		return ref;
	}

	@McpTool(generateOutputSchema = true, name = "edit_source", title = "Edit a source",
			description = "Changes a source for all its citations. What is left out stays as it is, and an empty text "
					+ "clears the field.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView editSource(
			@McpToolParam(description = "ID and title of the source, e.g. S0000 Baptize registry 1850 - 1867",
					required = true) String source,
			@McpToolParam(description = "New title", required = false) String title,
			@McpToolParam(description = "New author", required = false) String author,
			@McpToolParam(description = "New information about the publication", required = false) String publication,
			@McpToolParam(description = "ID and name of a repository that keeps it. If the source is already there, "
					+ "its call number changes", required = false) String repository,
			@McpToolParam(description = "Call number in that repository. An empty text clears it",
					required = false) String callNumber) {
		Draft.RepositoryRef keptIn = keptIn(repository, callNumber);
		return this.editor.change(this.editor.find(source, RecordType.SOURCE), Draft.Source.class, null, (draft) -> {
			if (StringUtils.hasText(title)) {
				draft.title = title.strip();
			}
			draft.author = (author != null) ? author : draft.author;
			draft.pubinfo = (publication != null) ? publication : draft.pubinfo;
			if (keptIn != null) {
				draft.reporefList.stream()
					.filter((known) -> known.ref.equals(keptIn.ref))
					.findFirst()
					.ifPresentOrElse(
							(known) -> known.callNumber = (callNumber != null) ? callNumber : known.callNumber,
							() -> draft.reporefList.add(keptIn));
			}
		});
	}

	@McpTool(generateOutputSchema = true, name = "create_citation", title = "Cite a source",
			description = "Creates a citation, a certain page of a source, and attaches it to the records that it "
					+ "proves.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView createCitation(
			@McpToolParam(description = "ID and title of the source", required = true) String source,
			@McpToolParam(description = PAGE, required = false) String page,
			@McpToolParam(description = "Date of the entry " + DateText.FORMAT, required = false) String date,
			@McpToolParam(description = "How much the source can be trusted. NORMAL by default",
					required = false) Confidence confidence,
			@McpToolParam(description = "IDs and names of the records that it proves: events, people, families, places",
					required = false) List<String> attachTo) {
		Draft.Citation citation = TreeEditor.draft(RecordType.CITATION, new Draft.Citation());
		citation.sourceHandle = this.editor.handle(source, RecordType.SOURCE);
		citation.page = page;
		citation.date = DateText.parse((date != null) ? date : "");
		citation.confidence = ((confidence != null) ? confidence : Confidence.NORMAL).ordinal();
		return this.editor.createAttached(RecordType.CITATION, citation, null, attachTo);
	}

	@McpTool(generateOutputSchema = true, name = "edit_citation", title = "Edit a citation",
			description = "Changes a citation for all records that it proves. What is left out stays as it is, and an "
					+ "empty text clears the field.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView editCitation(
			@McpToolParam(description = "ID and name of the citation, e.g. C0974 Census 1880, page 3",
					required = true) String citation,
			@McpToolParam(description = "ID and title of another source", required = false) String source,
			@McpToolParam(description = PAGE, required = false) String page,
			@McpToolParam(description = "New date of the entry " + DateText.FORMAT, required = false) String date,
			@McpToolParam(description = "How much the source can be trusted",
					required = false) Confidence confidence) {
		Known known = this.editor.find(citation, RecordType.CITATION);
		String newSource = StringUtils.hasText(source) ? this.editor.handle(source, RecordType.SOURCE) : null;
		Draft.Date newDate = (date != null) ? DateText.parse(date) : null;
		return this.editor.change(known, Draft.Citation.class, null, (draft) -> {
			draft.sourceHandle = (newSource != null) ? newSource : draft.sourceHandle;
			draft.page = (page != null) ? page : draft.page;
			draft.date = (newDate != null) ? newDate : draft.date;
			draft.confidence = (confidence != null) ? Integer.valueOf(confidence.ordinal()) : draft.confidence;
		});
	}

}

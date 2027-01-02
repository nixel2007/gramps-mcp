package io.github.nixel2007.gramps.tools;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.api.Draft;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.EventInput;
import io.github.nixel2007.gramps.edit.Kinds;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.view.TreeReader.Known;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * People and their families.
 */
@Component
class PeopleTools {

	private static final String PERSON = "ID and name of the person, e.g. I0044 Lewis Garner";

	private static final String FAMILY = "ID and name of the family, e.g. F0017 Lewis Garner & Luella Martel";

	private static final String EVENTS = "Events to create together with the record";

	private static final String SOURCES = "IDs and names of the citations that prove the record as a whole";

	private static final String RELATION = "Birth by default, or Adopted, Stepchild, Foster, Sponsored, Unknown";

	private final TreeEditor editor;

	PeopleTools(TreeEditor editor) {
		this.editor = editor;
	}

	/**
	 * In the order of the numbers by which Gramps keeps them.
	 */
	enum Sex {

		FEMALE, MALE, UNKNOWN, OTHER

	}

	enum Member {

		FATHER, MOTHER, CHILD

	}

	@McpTool(generateOutputSchema = true, name = "create_person", title = "Create a person",
			description = "Creates a person, together with events and a place among the children of a family. Look for "
					+ "the person with search_tree first: this does not check for duplicates.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView createPerson(
			@McpToolParam(description = "Given name, with the patronymic if there is one",
					required = false) String givenName,
			@McpToolParam(description = "Surname at birth", required = false) String surname,
			@McpToolParam(description = "Sex", required = true) Sex sex,
			@McpToolParam(description = EVENTS, required = false) List<EventInput> events,
			@McpToolParam(description = "ID and name of the family where the person is a child",
					required = false) String parents,
			@McpToolParam(description = SOURCES, required = false) List<String> sources) {
		if (!StringUtils.hasText(givenName) && !StringUtils.hasText(surname)) {
			throw new IllegalArgumentException("Give at least one of givenName and surname.");
		}
		Kinds kinds = this.editor.kinds();
		Draft.Person person = TreeEditor.draft(RecordType.PERSON, new Draft.Person());
		person.gender = sex.ordinal();
		person.primaryName = name(kinds.of("name_types", "Birth Name"), givenName, surname, null);
		person.citationList.addAll(this.editor.citations(sources));
		List<Draft.Event> newEvents = this.editor.events(events, kinds);
		TreeEditor.addEvents(person, newEvents);
		List<String> eventTypes = newEvents.stream().map((event) -> event.type).toList();
		person.birthRefIndex = eventTypes.indexOf("Birth");
		person.deathRefIndex = eventTypes.indexOf("Death");
		List<Known> families = StringUtils.hasText(parents) ? List.of(this.editor.find(parents, RecordType.FAMILY))
				: List.of();
		return this.editor.create(RecordType.PERSON, TreeEditor.with(newEvents, person), kinds, families,
				(family, handle) -> ((Draft.Family) family).childRefList.add(child(handle, null, null, kinds)));
	}

	private static Draft.Name name(String type, String givenName, String surname, String suffix) {
		Draft.Name name = new Draft.Name();
		name.type = type;
		name.firstName = (givenName != null) ? givenName.strip() : "";
		name.setSurname((surname != null) ? surname.strip() : "");
		name.suffix = (suffix != null) ? suffix.strip() : "";
		return name;
	}

	@McpTool(generateOutputSchema = true, name = "edit_person", title = "Edit a person",
			description = "Changes the main name or the sex of a person. What is left out stays as it is. For events, "
					+ "sources and notes there are other tools.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView editPerson(@McpToolParam(description = PERSON, required = true) String person,
			@McpToolParam(description = "New given name", required = false) String givenName,
			@McpToolParam(description = "New surname. An empty text removes it", required = false) String surname,
			@McpToolParam(description = "New suffix, e.g. Jr. An empty text removes it",
					required = false) String suffix,
			@McpToolParam(description = "New sex", required = false) Sex sex) {
		return this.editor.change(this.editor.find(person, RecordType.PERSON), Draft.Person.class, null, (draft) -> {
			if (givenName != null) {
				draft.primaryName.firstName = givenName.strip();
			}
			if (surname != null) {
				draft.primaryName.setSurname(surname.strip());
			}
			if (suffix != null) {
				draft.primaryName.suffix = suffix.strip();
			}
			if (sex != null) {
				draft.gender = sex.ordinal();
			}
		});
	}

	@McpTool(generateOutputSchema = true, name = "add_name", title = "Add another name",
			description = "Adds one more name to a person, for example the surname after the marriage. The main name "
					+ "stays.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView addName(@McpToolParam(description = PERSON, required = true) String person,
			@McpToolParam(description = "Kind of the name: Married Name, Birth Name, Also Known As or another one",
					required = true) String type,
			@McpToolParam(description = "Given name", required = false) String givenName,
			@McpToolParam(description = "Surname", required = false) String surname,
			@McpToolParam(description = "IDs and names of the citations that prove the name",
					required = false) List<String> sources) {
		Kinds kinds = this.editor.kinds();
		Draft.Name name = name(kinds.of("name_types", type), givenName, surname, null);
		name.citationList = this.editor.citations(sources);
		return this.editor.change(this.editor.find(person, RecordType.PERSON), Draft.Person.class, kinds,
				(draft) -> draft.alternateNames.add(name));
	}

	@McpTool(generateOutputSchema = true, name = "delete_name", title = "Delete another name",
			description = "Deletes one of the other names of a person. The main name can only be changed, with "
					+ "edit_person.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView deleteName(@McpToolParam(description = PERSON, required = true) String person,
			@McpToolParam(description = "Given name as it is in the name to delete", required = false) String givenName,
			@McpToolParam(description = "Surname as it is in the name to delete", required = false) String surname) {
		Draft.Name wanted = name(null, givenName, surname, null);
		return this.editor.change(this.editor.find(person, RecordType.PERSON), Draft.Person.class, null, (draft) -> {
			Draft.Name found = draft.alternateNames.stream()
				.filter((name) -> isSame(name, wanted))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(isSame(draft.primaryName, wanted)
						? "This is the main name. Change it with edit_person."
						: "The person has no other name like that. get_person lists them in otherNames."));
			draft.alternateNames.remove(found);
		});
	}

	private static boolean isSame(Draft.Name one, Draft.Name other) {
		return one.given().equals(other.given()) && one.surname().equals(other.surname());
	}

	@McpTool(generateOutputSchema = true, name = "create_family", title = "Create a family",
			description = "Joins people who are already in the tree into a family: parents, children or both. Look at "
					+ "get_person first, the family may be there.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView createFamily(
			@McpToolParam(description = "ID and name of the father or husband", required = false) String father,
			@McpToolParam(description = "ID and name of the mother or wife", required = false) String mother,
			@McpToolParam(description = "Married, Unmarried, Civil Union or Unknown. Unknown by default",
					required = false) String relationship,
			@McpToolParam(description = "IDs and names of the children, in the order of birth",
					required = false) List<String> children,
			@McpToolParam(description = EVENTS, required = false) List<EventInput> events,
			@McpToolParam(description = SOURCES, required = false) List<String> sources) {
		Kinds kinds = this.editor.kinds();
		Draft.Family family = TreeEditor.draft(RecordType.FAMILY, new Draft.Family());
		family.type = kinds.of("family_relation_types",
				StringUtils.hasText(relationship) ? relationship : "Unknown");
		family.fatherHandle = StringUtils.hasText(father) ? this.editor.handle(father, RecordType.PERSON) : null;
		family.motherHandle = StringUtils.hasText(mother) ? this.editor.handle(mother, RecordType.PERSON) : null;
		family.childRefList = Stream.ofNullable(children)
			.flatMap(List::stream)
			.map((child) -> child(this.editor.handle(child, RecordType.PERSON), null, null, kinds))
			.toList();
		if (family.fatherHandle == null && family.motherHandle == null && family.childRefList.isEmpty()) {
			throw new IllegalArgumentException("A family needs at least one person.");
		}
		family.citationList.addAll(this.editor.citations(sources));
		List<Draft.Event> newEvents = this.editor.events(events, kinds);
		TreeEditor.addEvents(family, newEvents);
		return this.editor.create(RecordType.FAMILY, TreeEditor.with(newEvents, family), kinds, List.of(),
				(draft, handle) -> {
				});
	}

	@McpTool(generateOutputSchema = true, name = "edit_family", title = "Edit a family",
			description = "Changes the relationship of the parents.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView editFamily(@McpToolParam(description = FAMILY, required = true) String family,
			@McpToolParam(description = "Married, Unmarried, Civil Union or Unknown",
					required = true) String relationship) {
		Kinds kinds = this.editor.kinds();
		return this.editor.change(this.editor.find(family, RecordType.FAMILY), Draft.Family.class, kinds,
				(draft) -> draft.type = kinds.of("family_relation_types", relationship));
	}

	@McpTool(generateOutputSchema = true, name = "add_to_family", title = "Add a person to a family",
			description = "Adds a child or a missing parent to a family.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView addToFamily(@McpToolParam(description = FAMILY, required = true) String family,
			@McpToolParam(description = PERSON, required = true) String person,
			@McpToolParam(description = "Who the person is in the family", required = true) Member as,
			@McpToolParam(description = "Relation of a child to the father: " + RELATION,
					required = false) String relationToFather,
			@McpToolParam(description = "Relation of a child to the mother: " + RELATION,
					required = false) String relationToMother) {
		Kinds kinds = this.editor.kinds();
		Known known = this.editor.find(person, RecordType.PERSON);
		return this.editor.change(this.editor.find(family, RecordType.FAMILY), Draft.Family.class, kinds, (draft) -> {
			if (isIn(draft, known.handle())) {
				throw new IllegalArgumentException(known.record() + " is in this family already.");
			}
			switch (as) {
				case FATHER -> {
					requireVacant(draft.fatherHandle, "father");
					draft.fatherHandle = known.handle();
				}
				case MOTHER -> {
					requireVacant(draft.motherHandle, "mother");
					draft.motherHandle = known.handle();
				}
				case CHILD -> draft.childRefList.add(child(known.handle(), relationToFather, relationToMother, kinds));
			}
		});
	}

	private static void requireVacant(String handle, String parent) {
		if (StringUtils.hasText(handle)) {
			throw new IllegalArgumentException(
					"The family already has a " + parent + ". Take the person out with remove_from_family first.");
		}
	}

	private static boolean isIn(Draft.Family family, String person) {
		return person.equals(family.fatherHandle) || person.equals(family.motherHandle)
				|| family.childRefList.stream().anyMatch((child) -> child.ref.equals(person));
	}

	private static Draft.ChildRef child(String handle, String toFather, String toMother, Kinds kinds) {
		Draft.ChildRef child = new Draft.ChildRef();
		child.ref = handle;
		child.frel = kinds.of("child_reference_types", StringUtils.hasText(toFather) ? toFather : "Birth");
		child.mrel = kinds.of("child_reference_types", StringUtils.hasText(toMother) ? toMother : "Birth");
		return child;
	}

	@McpTool(generateOutputSchema = true, name = "remove_from_family", title = "Take a person out of a family",
			description = "Takes a child or a parent out of a family. The person stays in the tree.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView removeFromFamily(@McpToolParam(description = FAMILY, required = true) String family,
			@McpToolParam(description = PERSON, required = true) String person) {
		Known known = this.editor.find(person, RecordType.PERSON);
		return this.editor.change(this.editor.find(family, RecordType.FAMILY), Draft.Family.class, null, (draft) -> {
			if (!isIn(draft, known.handle())) {
				throw new IllegalArgumentException(known.record() + " is not in this family.");
			}
			draft.fatherHandle = known.handle().equals(draft.fatherHandle) ? null : draft.fatherHandle;
			draft.motherHandle = known.handle().equals(draft.motherHandle) ? null : draft.motherHandle;
			draft.childRefList = new ArrayList<>(
					draft.childRefList.stream().filter((child) -> !child.ref.equals(known.handle())).toList());
		});
	}

}

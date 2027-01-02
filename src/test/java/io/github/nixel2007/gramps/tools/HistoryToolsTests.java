package io.github.nixel2007.gramps.tools;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jayway.jsonpath.DocumentContext;
import io.github.nixel2007.gramps.FakeGramps;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@EnabledIfEnvironmentVariable(named = "TEST_GRAMPS_URL", matches = ".+")
class HistoryToolsTests extends LiveToolsTest {

	@Test
	void historyOfRecordShowsWhatWasAndWhatIs() throws Exception {
		String person = person("Егор", "Пробный");
		change("edit_person", "{\"person\": \"" + person + "\", \"givenName\": \"Георгий\", \"sex\": \"UNKNOWN\"}");

		DocumentContext history = read("get_history", "record", id(person));

		assertThat(history.<Integer>read("$.total")).isEqualTo(2);
		assertThat(history.<List<Integer>>read("$.edits[*].number")).isSortedAccordingTo((a, b) -> b - a);
		assertThat(history.<String>read("$.edits[0].user")).isEqualTo("tester");
		assertThat(Instant.parse(history.read("$.edits[0].time"))).isCloseTo(Instant.now(),
				within(5, java.time.temporal.ChronoUnit.MINUTES));
		assertThat(history.<String>read("$.edits[0].records[0].record")).isEqualTo(id(person) + " Георгий Пробный");
		assertThat(history.<String>read("$.edits[0].records[0].action")).isEqualTo("CHANGED");
		assertThat(history.<List<Map<String, Object>>>read("$.edits[0].records[0].changes")).containsExactlyInAnyOrder(
				Map.of("field", "name", "before", "Егор Пробный", "after", "Георгий Пробный"),
				Map.of("field", "sex", "before", "male", "after", "unknown"));
		assertThat(history.<String>read("$.edits[1].records[0].action")).isEqualTo("CREATED");
		assertThat(history.<String>read("$.edits[1].records[0].record")).isEqualTo(person);
	}

	@Test
	void linkedRecordsDatesAndKindsAreReadable() throws Exception {
		String place = create("create_place", "{\"name\": \"Демкино\", \"type\": \"Village\"}");
		String person = person("Егор", "Пробный");
		change("add_event", "{\"record\": \"" + person + "\", \"event\": {\"type\": \"Death\", \"date\": \"1801\"}}");
		String death = eventsOf(person).getFirst();
		change("edit_event", "{\"event\": \"" + death + "\", \"type\": \"Burial\", "
				+ "\"date\": \"between 1802 and 1803 (Julian)\", \"place\": \"" + place + "\"}");

		assertThat(read("get_history", "record", person).<List<Map<String, Object>>>read(
				"$.edits[*].records[*].changes[*]"))
			.containsExactly(Map.of("field", "events", "after", id(death) + " Burial"));
		assertThat(read("get_history", "record", id(death)).<List<Map<String, Object>>>read(
				"$.edits[0].records[0].changes"))
			.containsExactlyInAnyOrder(Map.of("field", "kind", "before", "Death", "after", "Burial"),
					Map.of("field", "date", "before", "1801", "after", "between 1802 and 1803 (Julian)"),
					Map.of("field", "place", "after", place));
	}

	@Test
	void historyOfTheTreeNamesDeletedRecordsToo() throws Exception {
		String person = person("Егор", "Удалённый");
		change("delete_records", "{\"records\": [\"" + person + "\"]}");

		DocumentContext history = change("get_history", "{}");

		assertThat(history.<Integer>read("$.total")).isGreaterThan(1);
		assertThat(history.<String>read("$.edits[0].records[0].record")).isEqualTo(person);
		assertThat(history.<String>read("$.edits[0].records[0].action")).isEqualTo("DELETED");
		assertThat(history.<String>read("$.edits[1].records[0].action")).isEqualTo("CREATED");
	}

	@Test
	void editIsUndone() throws Exception {
		String person = person("Егор", "Пробный");
		change("edit_person", "{\"person\": \"" + person + "\", \"givenName\": \"Георгий\"}");

		DocumentContext undone = undo(lastEdit(id(person)));

		assertThat(undone.<String>read("$.action")).isEqualTo("UNDONE");
		assertThat(undone.<String>read("$.record")).isEqualTo(person);
		assertThat(undone.<List<Map<String, Object>>>read("$.changes")).containsExactly(
				Map.of("field", "person", "before", id(person) + " Георгий Пробный", "after", person));
		assertThat(read("get_person", "person", person).<String>read("$.person")).isEqualTo(person);
	}

	@Test
	void deletedRecordComesBackWithItsLinks() throws Exception {
		String father = person("Иван", "Пробный");
		String family = create("create_family",
				"{\"father\": \"" + father + "\", \"children\": [\"" + person("Пётр", "Пробный") + "\"]}");
		change("delete_records", "{\"records\": [\"" + father + "\"], \"evenIfUsed\": true}");

		DocumentContext undone = undo(change("get_history", "{}").read("$.edits[0].number"));

		assertThat(undone.<List<String>>read("$.restored")).containsExactly(father);
		assertThat(undone.<List<String>>read("$.alsoChanged")).containsExactly(family);
		assertThat(undone.<Map<String, Object>>read("$")).doesNotContainKey("deleted");
		assertThat(read("get_family", "family", family).<String>read("$.father.person")).isEqualTo(father);
	}

	@Test
	void mergeIsUndone() throws Exception {
		String kept = person("Егор", "Пробный");
		String duplicate = person("Егор", "Пробник");
		String family = create("create_family", "{\"father\": \"" + duplicate + "\"}");
		change("merge_records", "{\"keep\": \"" + kept + "\", \"duplicate\": \"" + duplicate + "\"}");

		DocumentContext undone = undo(lastEdit(id(kept)));

		assertThat(undone.<List<String>>read("$.restored")).containsExactly(duplicate);
		assertThat(read("get_family", "family", id(family)).<String>read("$.father.person")).isEqualTo(duplicate);
		assertThat(read("get_person", "person", kept).<Map<String, Object>>read("$")).doesNotContainKeys("otherNames",
				"families", "attributes");
	}

	@Test
	void newRecordIsDeletedByUndo() throws Exception {
		String person = person("Егор", "Пробный");

		assertThat(undo(lastEdit(id(person))).<List<String>>read("$.deleted")).containsExactly(person);
		assertThat(error("get_person", "{\"person\": \"" + id(person) + "\"}")).contains("There is no person");
	}

	@Test
	void editIsNotUndoneIfTheRecordHasChangedSince() throws Exception {
		String person = person("Егор", "Пробный");
		change("edit_person", "{\"person\": \"" + person + "\", \"givenName\": \"Георгий\"}");
		int first = lastEdit(id(person));
		change("edit_person", "{\"person\": \"" + id(person) + "\", \"givenName\": \"Юрий\"}");
		int second = lastEdit(id(person));

		assertThat(error("undo_edit", "{\"edit\": " + first + "}")).contains(id(person) + " Юрий Пробный")
			.contains("edit " + second);
		assertThat(read("get_person", "person", id(person)).<String>read("$.person")).endsWith(" Юрий Пробный");

		undo(second);
		undo(first);
		assertThat(read("get_person", "person", id(person)).<String>read("$.person")).isEqualTo(person);
	}

	/**
	 * Gramps Web compares only the record itself and would leave the event with a link to
	 * nowhere.
	 */
	@Test
	void newRecordThatOthersUseStays() throws Exception {
		String place = create("create_place", "{\"name\": \"Демкино\", \"type\": \"Village\"}");
		int creation = lastEdit(id(place));
		String person = person("Егор", "Пробный");
		change("add_event", "{\"record\": \"" + person + "\", \"event\": {\"type\": \"Birth\", \"place\": \"" + place
				+ "\"}}");

		assertThat(error("undo_edit", "{\"edit\": " + creation + "}")).contains(eventsOf(person).getFirst())
			.contains("Nothing is undone");
		assertThat(read("get_record", "record", id(place)).<String>read("$.record")).isEqualTo(place);
	}

	@Test
	void linkToRecordDeletedSinceDoesNotComeBack() throws Exception {
		String person = person("Егор", "Пробный");
		String note = create("add_note", "{\"text\": \"О Егоре\", \"attachTo\": [\"" + person + "\"]}");
		change("detach", "{\"record\": \"" + person + "\", \"items\": [\"" + note + "\"]}");
		int detaching = lastEdit(id(person));
		change("delete_records", "{\"records\": [\"" + note + "\"]}");
		int deletion = change("get_history", "{}").read("$.edits[0].number");

		assertThat(error("undo_edit", "{\"edit\": " + detaching + "}")).contains(note)
			.contains("Nothing is undone")
			.contains("edit " + deletion);
		assertThat(read("get_person", "person", person).<Map<String, Object>>read("$")).doesNotContainKey("notes");
	}

	/**
	 * People make tags in Gramps Web, and it does not take them off when they are deleted.
	 */
	@Test
	void newTagThatIsUsedStays() throws Exception {
		String tag = saved(HttpMethod.POST, "/tags/", tag());
		int creation = change("get_history", "{}").read("$.edits[0].number");
		String note = saved(HttpMethod.POST, "/notes/", note(tag));

		assertThat(error("undo_edit", "{\"edit\": " + creation + "}")).contains("О метке")
			.contains("Nothing is undone")
			.contains("in Gramps Web");

		saved(HttpMethod.PUT, "/notes/" + note, note(note, null));
		assertThat(undo(creation).<List<String>>read("$.deleted")).singleElement().asString().startsWith("Tag ");
	}

	@Test
	void tagDeletedSinceDoesNotComeBackOnRecords() throws Exception {
		String tag = saved(HttpMethod.POST, "/tags/", tag());
		String note = saved(HttpMethod.POST, "/notes/", note(tag));
		saved(HttpMethod.PUT, "/notes/" + note, note(note, null));
		int takingOff = change("get_history", "{}").read("$.edits[0].number");
		saved(HttpMethod.DELETE, "/tags/" + tag, Map.of());
		int deletion = change("get_history", "{}").read("$.edits[0].number");

		assertThat(error("undo_edit", "{\"edit\": " + takingOff + "}")).contains("Nothing is undone")
			.contains("edit " + deletion);

		undo(deletion);
		assertThat(undo(takingOff).<String>read("$.action")).isEqualTo("UNDONE");
	}

	/**
	 * Gramps may save a record several times in one edit, a merge for example.
	 */
	@Test
	void recordSavedTwiceInOneEditIsListedOnce() throws Exception {
		Map<String, Object> record = send(HttpMethod.POST, "/notes/", Map.of("_class", "Note", "text", text("0")))
			.current();
		String note = record.get("gramps_id").toString();
		for (int i = 0; i < 11; i++) {
			Map<String, Object> first = withText(record, i + "a");
			Map<String, Object> second = withText(record, String.valueOf(i + 1));
			send(HttpMethod.POST, "/transactions/", List.of(update(record, first), update(first, second)));
			record = second;
		}

		DocumentContext latest = read("get_history", "record", note);
		DocumentContext oldest = change("get_history", "{\"record\": \"" + note + "\", \"page\": 2}");

		assertThat(latest.<Integer>read("$.total")).isEqualTo(12);
		assertThat(latest.<List<Integer>>read("$.edits[*].number")).hasSize(10).doesNotHaveDuplicates();
		assertThat(latest.<List<Map<String, Object>>>read("$.edits[0].records[*].changes[*]"))
			.containsExactly(Map.of("field", "text", "before", "10", "after", "11"));
		assertThat(oldest.<List<Map<String, Object>>>read("$.edits[0].records[*].changes[*]"))
			.containsExactly(Map.of("field", "text", "before", "0", "after", "1"));
		assertThat(oldest.<List<String>>read("$.edits[*].records[*].action")).containsExactly("CHANGED", "CREATED");
	}

	private static Map<String, Object> withText(Map<String, Object> note, String text) {
		Map<String, Object> changed = new HashMap<>(note);
		changed.put("text", text(text));
		return changed;
	}

	private static Map<String, Object> text(String text) {
		return Map.of("_class", "StyledText", "string", text, "tags", List.of());
	}

	private static Map<String, Object> update(Map<String, Object> before, Map<String, Object> after) {
		return Map.of("type", "update", "_class", before.get("_class"), "handle", before.get("handle"), "old", before,
				"new", after);
	}

	private static Map<String, Object> tag() {
		return Map.of("_class", "Tag", "name", "Метка " + UUID.randomUUID(), "color", "#000000", "priority", 0);
	}

	private static Map<String, Object> note(String tag) {
		return Map.of("_class", "Note", "text", Map.of("_class", "StyledText", "string", "О метке"), "tag_list",
				List.of(tag));
	}

	private Map<String, Object> note(String handle, String tag) {
		Map<String, Object> note = new HashMap<>(gramps().get()
			.uri("/notes/" + handle)
			.retrieve()
			.body(new ParameterizedTypeReference<Map<String, Object>>() {
			}));
		note.put("_class", "Note");
		note.put("text", Map.of("_class", "StyledText", "string", "О метке"));
		note.put("tag_list", Stream.ofNullable(tag).toList());
		return note;
	}

	/**
	 * Does what the tools do not do.
	 * @return the handle
	 */
	private static String saved(HttpMethod method, String path, Map<String, Object> record) {
		return send(method, path, record).handle();
	}

	private static Saved send(HttpMethod method, String path, Object body) {
		return gramps().method(method)
			.uri(path)
			.body(body)
			.retrieve()
			.body(new ParameterizedTypeReference<List<Saved>>() {
			})
			.getFirst();
	}

	private record Saved(String handle, @JsonProperty("new") Map<String, Object> current) {
	}

	private static RestClient gramps() {
		RestClient client = RestClient.create(System.getenv("TEST_GRAMPS_URL") + "/api");
		Map<String, String> tokens = client.post()
			.uri("/token/")
			.body(Map.of("username", FakeGramps.USERNAME, "password", FakeGramps.PASSWORD))
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return client.mutate().defaultHeaders((headers) -> headers.setBearerAuth(tokens.get("access_token"))).build();
	}

	/**
	 * Gramps does not mind two records with the same ID, but then the tools cannot tell them
	 * apart.
	 */
	@Test
	void recordDoesNotComeBackIfItsIdIsTaken() throws Exception {
		String note = create("add_note", "{\"text\": \"Старая\", \"attachTo\": [\"" + person("Егор", "Пробный") + "\"]}");
		change("delete_records", "{\"records\": [\"" + note + "\"], \"evenIfUsed\": true}");
		int deletion = change("get_history", "{}").read("$.edits[0].number");
		saved(HttpMethod.POST, "/notes/", Map.of("_class", "Note", "gramps_id", id(note), "text", text("Новая")));

		assertThat(error("undo_edit", "{\"edit\": " + deletion + "}")).contains("Nothing is undone")
			.contains(id(note) + " Новая");

		change("delete_records", "{\"records\": [\"" + id(note) + "\"]}");
		assertThat(undo(deletion).<List<String>>read("$.restored")).containsExactly(note);
	}

	@Test
	void laterDeletionIsNamed() throws Exception {
		String person = person("Егор", "Пробный");
		change("edit_person", "{\"person\": \"" + person + "\", \"givenName\": \"Георгий\"}");
		int edit = lastEdit(id(person));
		change("delete_records", "{\"records\": [\"" + id(person) + "\"]}");
		int deletion = change("get_history", "{}").read("$.edits[0].number");

		assertThat(error("undo_edit", "{\"edit\": " + edit + "}")).contains(id(person) + " Георгий Пробный")
			.contains("edit " + deletion);
	}

	@Test
	void unknownEditIsReported() throws Exception {
		assertThat(error("undo_edit", "{\"edit\": 999999999}")).contains("There is no edit 999999999")
			.contains("get_history");
	}

	private DocumentContext undo(int edit) throws Exception {
		return change("undo_edit", "{\"edit\": " + edit + "}");
	}

	private int lastEdit(String record) throws Exception {
		return read("get_history", "record", record).read("$.edits[0].number");
	}

}

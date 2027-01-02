package io.github.nixel2007.gramps.tools;

import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.DocumentContext;
import io.github.nixel2007.gramps.FakeGramps;
import io.github.nixel2007.gramps.ServerTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Edits go to a real Gramps Web, because only it knows which records it accepts. Every
 * test makes its own records: see "Development" in the README.
 */
@EnabledIfEnvironmentVariable(named = "TEST_GRAMPS_URL", matches = ".+")
class EditToolsTests extends ServerTest {

	private String token;

	@DynamicPropertySource
	static void liveGramps(DynamicPropertyRegistry registry) {
		registry.add("app.gramps-url", () -> System.getenv("TEST_GRAMPS_URL"));
	}

	@BeforeEach
	void connect() throws Exception {
		this.token = connectedAgent();
	}

	@Test
	void personIsCreatedWithEvents() throws Exception {
		String place = create("create_place", "{\"name\": \"Демкино\", \"type\": \"village\"}");
		String source = create("create_source", "{\"title\": \"Ревизская сказка 1782\"}");
		String citation = create("create_citation", "{\"source\": \"" + source + "\", \"page\": \"л. 356\"}");

		DocumentContext created = change("create_person", """
				{"givenName": "Егор Иванович", "surname": "Пробный", "sex": "MALE", "events": [
				{"type": "birth", "date": "about 1733 (Julian)", "place": "%s", "sources": ["%s"]},
				{"type": "Census", "date": "1782", "description": "однодворцы"}], "sources": ["%s"]}"""
			.formatted(place, citation, citation));

		assertThat(created.<String>read("$.record")).matches("I\\d+ Егор Иванович Пробный");
		assertThat(created.<String>read("$.action")).isEqualTo("CREATED");
		assertThat(created.<String>read("$.link")).endsWith("/person/" + id(created.read("$.record")));
		DocumentContext person = read("get_person", "person", created.read("$.record"));
		assertThat(person.<String>read("$.sex")).isEqualTo("male");
		assertThat(person.<List<String>>read("$.events[*].event")).hasSize(2)
			.satisfiesExactly((birth) -> assertThat(birth).endsWith(" Birth"),
					(census) -> assertThat(census).endsWith(" Census"));
		assertThat(person.<String>read("$.events[0].date")).isEqualTo("about 1733 (Julian)");
		assertThat(person.<String>read("$.events[0].place")).isEqualTo("Демкино");
		assertThat(person.<List<String>>read("$.events[0].sources")).containsExactly(citation);
		assertThat(person.<String>read("$.events[1].description")).isEqualTo("однодворцы");
		assertThat(person.<List<String>>read("$.sources")).containsExactly(citation);
	}

	/**
	 * Gramps Web shows the dates next to a name only if the person says which of the events
	 * is the birth and which is the death.
	 */
	@Test
	void newPersonHasBirthAndDeathRightAway() throws Exception {
		String family = create("create_family",
				"{\"father\": \"" + person("Иван", "Пробный") + "\", \"relationship\": \"married\"}");

		create("create_person", """
				{"givenName": "Егор", "surname": "Пробный", "sex": "MALE", "parents": "%s", "events": [
				{"type": "Census", "date": "1782"}, {"type": "birth", "date": "1733"},
				{"type": "Birth", "date": "1735"}, {"type": "Death", "date": "1801"}]}""".formatted(family));

		DocumentContext read = read("get_family", "family", family);
		assertThat(read.<String>read("$.children[0].birth")).isEqualTo("1733");
		assertThat(read.<String>read("$.children[0].death")).isEqualTo("1801");
	}

	@Test
	void editShowsWhatWasAndWhatIs() throws Exception {
		String person = person("Егор", "Пробный");

		DocumentContext edited = change("edit_person",
				"{\"person\": \"" + person + "\", \"givenName\": \"Георгий\", \"sex\": \"UNKNOWN\"}");

		assertThat(edited.<String>read("$.action")).isEqualTo("CHANGED");
		assertThat(edited.<String>read("$.record")).isEqualTo(id(person) + " Георгий Пробный");
		assertThat(edited.<List<Map<String, String>>>read("$.changes")).containsExactly(
				Map.of("field", "person", "before", person, "after", id(person) + " Георгий Пробный"),
				Map.of("field", "sex", "before", "male", "after", "unknown"));
	}

	@Test
	void editKeepsEverythingItDoesNotKnow() throws Exception {
		Map<String, Object> before = storedPerson("I0044");
		assertThat((List<?>) before.get("address_list")).isNotEmpty();

		change("edit_person", "{\"person\": \"I0044\", \"suffix\": \"Jr\"}");
		DocumentContext back = change("edit_person", "{\"person\": \"I0044\", \"suffix\": \"Sr\"}");

		assertThat(back.<List<String>>read("$.changes[*].field")).containsExactly("person");
		assertThat(storedPerson("I0044")).isEqualTo(before);
	}

	/**
	 * @return everything that Gramps Web holds, also what the tools do not show
	 */
	private static Map<String, Object> storedPerson(String id) {
		RestClient gramps = RestClient.create(System.getenv("TEST_GRAMPS_URL") + "/api");
		Map<?, ?> tokens = gramps.post()
			.uri("/token/")
			.body(Map.of("username", FakeGramps.USERNAME, "password", FakeGramps.PASSWORD))
			.retrieve()
			.body(Map.class);
		Map<String, Object> person = gramps.get()
			.uri("/people/?gramps_id={id}", id)
			.headers((headers) -> headers.setBearerAuth((String) tokens.get("access_token")))
			.retrieve()
			.body(new ParameterizedTypeReference<List<Map<String, Object>>>() {
			})
			.getFirst();
		person.remove("change");
		return person;
	}

	@Test
	void wrongNameStopsTheEdit() throws Exception {
		String person = person("Егор", "Пробный");

		assertThat(error("edit_person", "{\"person\": \"" + id(person) + " Иван\", \"givenName\": \"Пётр\"}"))
			.startsWith(id(person) + " is Егор Пробный, not Иван");
		assertThat(read("get_person", "person", person).<String>read("$.person")).isEqualTo(person);
	}

	@Test
	void namesAreAddedAndDeleted() throws Exception {
		String person = person("Мария", "Пробная");

		DocumentContext added = change("add_name", "{\"person\": \"" + person
				+ "\", \"type\": \"married name\", \"givenName\": \"Мария\", \"surname\": \"Вторая\"}");
		DocumentContext deleted = change("delete_name",
				"{\"person\": \"" + person + "\", \"givenName\": \"Мария\", \"surname\": \"Вторая\"}");

		assertThat(added.<List<String>>read("$.changes[*].field")).containsExactly("otherNames");
		assertThat(added.<String>read("$.changes[0].after")).isEqualTo("Мария Вторая (Married Name)");
		assertThat(deleted.<String>read("$.changes[0].before")).contains("Вторая");
		assertThat(error("delete_name",
				"{\"person\": \"" + person + "\", \"givenName\": \"Мария\", \"surname\": \"Пробная\"}"))
			.contains("main name");
	}

	@Test
	void familyJoinsPeople() throws Exception {
		String father = person("Иван", "Пробный");
		String mother = create("create_person", "{\"givenName\": \"Анна\", \"sex\": \"FEMALE\"}");
		String child = person("Пётр", "Пробный");

		String family = create("create_family", """
				{"father": "%s", "mother": "%s", "relationship": "married", "children": ["%s"],
				"events": [{"type": "Marriage", "date": "1801-02-10 (Julian)"}]}""".formatted(father, mother, child));
		String younger = create("create_person",
				"{\"givenName\": \"Фёкла\", \"surname\": \"Пробная\", \"sex\": \"FEMALE\", \"parents\": \"" + family + "\"}");

		DocumentContext read = read("get_family", "family", family);
		assertThat(read.<String>read("$.father.person")).isEqualTo(father);
		assertThat(read.<String>read("$.mother.person")).isEqualTo(mother);
		assertThat(read.<List<String>>read("$.children[*].person")).containsExactly(child, younger);
		assertThat(read.<String>read("$.events[0].date")).isEqualTo("1801-02-10 (Julian)");
		assertThat(read("get_person", "person", younger).<String>read("$.parents[0].family")).isEqualTo(family);

		change("remove_from_family", "{\"family\": \"" + family + "\", \"person\": \"" + child + "\"}");
		DocumentContext without = change("remove_from_family",
				"{\"family\": \"" + family + "\", \"person\": \"" + mother + "\"}");
		assertThat(without.<List<String>>read("$.changes[*].before")).anyMatch((before) -> before.startsWith(mother));
		String alone = without.read("$.record");
		change("add_to_family",
				"{\"family\": \"" + alone + "\", \"person\": \"" + child + "\", \"as\": \"CHILD\", \"relationToFather\": \"stepchild\"}");
		DocumentContext whole = change("add_to_family",
				"{\"family\": \"" + alone + "\", \"person\": \"" + mother + "\", \"as\": \"MOTHER\"}");
		assertThat(whole.<String>read("$.record")).isEqualTo(family);
		assertThat(error("add_to_family",
				"{\"family\": \"" + family + "\", \"person\": \"" + child + "\", \"as\": \"FATHER\"}"))
			.contains("is in this family already");
		assertThat(error("add_to_family", "{\"family\": \"" + family + "\", \"person\": \""
				+ person("Чужой", "Пробный") + "\", \"as\": \"FATHER\"}"))
			.contains("already has a father");
	}

	@Test
	void eventIsAddedAndEdited() throws Exception {
		String person = person("Егор", "Пробный");
		String place = create("create_place", "{\"name\": \"Захаркино\", \"type\": \"Village\"}");

		DocumentContext added = change("add_event", "{\"record\": \"" + person
				+ "\", \"event\": {\"type\": \"Death\", \"date\": \"between 1782 and 1795\"}}");
		String event = read("get_person", "person", person).read("$.events[0].event");
		DocumentContext edited = change("edit_event",
				"{\"event\": \"" + event + "\", \"date\": \"1790\", \"place\": \"" + place + "\"}");
		change("edit_event", "{\"event\": \"" + event + "\", \"place\": \"\"}");

		assertThat(added.<String>read("$.record")).isEqualTo(person);
		assertThat(added.<String>read("$.changes[0].after")).startsWith(event).contains("between 1782 and 1795");
		assertThat(edited.<List<Map<String, String>>>read("$.changes")).contains(
				Map.of("field", "date", "before", "between 1782 and 1795", "after", "1790"),
				Map.of("field", "place", "after", "Захаркино"));
		assertThat(read("get_person", "person", person).<List<Object>>read("$.events[*].place")).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "1769-03-18", "1769-03", "1769", "before 1800", "estimated after 1800-05 (Julian)",
			"estimated between 1782 and 1816 (Julian)", "calculated from 1782-02-01 to 1816-03", "from 1782",
			"to 1782", "about 1900-02-29 (Julian)", "calculated 1745", "between 1816-03 and 1816" })
	void dateIsTakenAsItIsShown(String date) throws Exception {
		String person = create("create_person",
				"{\"givenName\": \"Дата\", \"sex\": \"MALE\", \"events\": [{\"type\": \"Birth\", \"date\": \"" + date
						+ "\"}]}");

		assertThat(read("get_person", "person", person).<String>read("$.events[0].date")).isEqualTo(date);
	}

	@ParameterizedTest
	@ValueSource(strings = { "18.03.1769", "1900-02-29", "1900-13", "весной", "between 1782", "about",
			"between 1816 and 1782", "from 1816-05 to 1816-03" })
	void dateThatGrampsWouldMisunderstandIsRefused(String date) throws Exception {
		assertThat(error("create_person",
				"{\"givenName\": \"Дата\", \"sex\": \"MALE\", \"events\": [{\"type\": \"Birth\", \"date\": \"" + date
						+ "\"}]}"))
			.contains(date)
			.contains("about 1733");
	}

	@Test
	void placeHasPlacesAroundIt() throws Exception {
		String old = create("create_place", "{\"name\": \"Саратовская губерния\", \"type\": \"Губерния\"}");
		String later = create("create_place", "{\"name\": \"Пензенская область\", \"type\": \"Region\"}");

		String village = create("create_place", """
				{"name": "Старое Демкино", "type": "Village", "latitude": "52.9288", "longitude": "45.1641",
				"within": [{"place": "%s", "date": "before 1928"}, {"place": "%s", "date": "after 1939"}]}"""
			.formatted(old, later));
		DocumentContext edited = change("edit_place",
				"{\"place\": \"" + village + "\", \"name\": \"Демкино\", \"within\": [{\"place\": \"" + later + "\"}]}");
		DocumentContext person = change("create_person", "{\"givenName\": \"Место\", \"sex\": \"MALE\", \"events\": "
				+ "[{\"type\": \"Birth\", \"date\": \"1733\", \"place\": \"" + village.split(" ")[0] + "\"}]}");

		assertThat(edited.<String>read("$.record")).startsWith(id(village) + " Демкино");
		assertThat(edited.<List<String>>read("$.changes[*].field")).contains("record", "partOf");
		DocumentContext read = read("get_record", "record", id(village));
		assertThat(read.<List<String>>read("$.partOf")).containsExactly(later);
		assertThat(read.<String>read("$.coordinates")).isEqualTo("52.9288, 45.1641");
		assertThat(person.<String>read("$.action")).isEqualTo("CREATED");
	}

	@Test
	void sourceIsKeptInRepository() throws Exception {
		String archive = create("create_repository",
				"{\"name\": \"ГАТО\", \"type\": \"archive\", \"link\": \"https://gato.tularegion.ru\"}");

		DocumentContext created = change("create_source", """
				{"title": "Ревизская сказка 1782", "author": "Казённая палата", "publication": "Тула",
				"repository": "%s", "callNumber": "ф. 330, оп. 1, д. 3"}""".formatted(archive));
		DocumentContext edited = change("edit_source",
				"{\"source\": \"" + created.<String>read("$.record") + "\", \"author\": \"\"}");

		assertThat(read("get_record", "record", archive).<List<String>>read("$.usedIn"))
			.containsExactly(created.<String>read("$.record"));
		assertThat(edited.<List<Map<String, String>>>read("$.changes"))
			.containsExactly(Map.of("field", "author", "before", "Казённая палата"));
	}

	@Test
	void callNumberChangesOnlyWhenAsked() throws Exception {
		String archive = create("create_repository", "{\"name\": \"ГАТО\", \"type\": \"Archive\"}");
		String source = create("create_source", "{\"title\": \"Метрическая книга\", \"repository\": \"" + archive
				+ "\", \"callNumber\": \"ф. 93\"}");
		Map<String, Object> keptIn = read("get_record", "record", source).read("$.repositories[0]");
		String edit = "{\"source\": \"" + source + "\", \"repository\": \"" + keptIn.get("repository") + "\"";

		assertThat(keptIn).isEqualTo(Map.of("repository", archive, "callNumber", "ф. 93"));
		assertThat(change("edit_source", edit + "}").<String>read("$.action")).isEqualTo("UNCHANGED");
		assertThat(error("edit_source", "{\"source\": \"" + source + "\", \"callNumber\": \"ф. 94\"}"))
			.contains("repository");
		change("edit_source", edit + ", \"callNumber\": \"\"}");
		assertThat(read("get_record", "record", source).<Map<String, Object>>read("$.repositories[0]"))
			.isEqualTo(Map.of("repository", archive));
	}

	@Test
	void halfOfCoordinatesIsAChangeToo() throws Exception {
		String place = create("create_place", "{\"name\": \"Полдороги\", \"type\": \"Village\"}");

		DocumentContext edited = change("edit_place", "{\"place\": \"" + place + "\", \"latitude\": \"52.9\"}");

		assertThat(edited.<String>read("$.action")).isEqualTo("CHANGED");
		assertThat(edited.<List<Map<String, String>>>read("$.changes"))
			.containsExactly(Map.of("field", "coordinates", "after", "52.9, ?"));
	}

	@Test
	void citationIsAttachedWhereItIsNeeded() throws Exception {
		String person = person("Егор", "Пробный");
		String source = create("create_source", "{\"title\": \"Ревизская сказка 1795\"}");

		DocumentContext created = change("create_citation", """
				{"source": "%s", "page": "л. 1", "date": "1795", "confidence": "HIGH", "attachTo": ["%s"]}"""
			.formatted(source, person));
		String citation = created.read("$.record");
		DocumentContext edited = change("edit_citation", "{\"citation\": \"" + citation + "\", \"page\": \"л. 2\"}");

		assertThat(citation).endsWith("Ревизская сказка 1795, л. 1");
		assertThat(created.<List<String>>read("$.alsoChanged")).containsExactly(person);
		assertThat(edited.<String>read("$.record")).endsWith("л. 2");
		assertThat(read("get_person", "person", person).<List<String>>read("$.sources"))
			.containsExactly(edited.<String>read("$.record"));
		assertThat(read("get_record", "record", edited.read("$.record")).<String>read("$.confidence")).isEqualTo("High");
	}

	@Test
	void noteIsWrittenAndEdited() throws Exception {
		String person = person("Егор", "Пробный");

		DocumentContext created = change("add_note",
				"{\"text\": \"Первая строка\\nвторая\", \"type\": \"research\", \"attachTo\": [\"" + person + "\"]}");
		String note = created.read("$.record");
		DocumentContext edited = change("edit_note", "{\"note\": \"" + id(note) + "\", \"text\": \"Другое\"}");

		assertThat(read("get_person", "person", person).<String>read("$.notes[0].note")).endsWith(" Другое");
		assertThat(read("get_person", "person", person).<String>read("$.notes[0].type")).isEqualTo("Research");
		assertThat(edited.<List<Map<String, String>>>read("$.changes"))
			.contains(Map.of("field", "text", "before", "Первая строка\nвторая", "after", "Другое"));
	}

	@Test
	void recordsAreAttachedAndDetached() throws Exception {
		String person = person("Егор", "Пробный");
		String other = person("Исай", "Пробный");
		String note = create("add_note", "{\"text\": \"Общая заметка\", \"attachTo\": [\"" + other + "\"]}");

		DocumentContext attached = change("attach",
				"{\"record\": \"" + person + "\", \"items\": [\"" + note + "\", \"O0000\"]}");
		DocumentContext again = change("attach", "{\"record\": \"" + person + "\", \"items\": [\"" + note + "\"]}");
		DocumentContext detached = change("detach", "{\"record\": \"" + person + "\", \"items\": [\"O0000\"]}");

		assertThat(attached.<List<String>>read("$.changes[*].field")).containsExactlyInAnyOrder("notes", "media");
		assertThat(again.<String>read("$.action")).isEqualTo("UNCHANGED");
		assertThat(detached.<String>read("$.changes[0].before")).startsWith("O0000 ");
		assertThat(read("get_person", "person", person).<String>read("$.notes[0].note")).isEqualTo(note);
		assertThat(error("attach", "{\"record\": \"" + person + "\", \"items\": [\"P0001\"]}")).contains("P0001");
		assertThat(error("detach", "{\"record\": \"" + person + "\", \"items\": [\"O0001\"]}")).contains("O0001");
	}

	@Test
	void witnessTakesPartInTheEventOfAnother() throws Exception {
		String groom = create("create_person", "{\"givenName\": \"Жених\", \"sex\": \"MALE\", \"events\": "
				+ "[{\"type\": \"Engagement\"}]}");
		String witness = person("Свидетель", "Пробный");
		String event = read("get_person", "person", groom).read("$.events[0].event");

		change("attach", "{\"record\": \"" + witness + "\", \"items\": [\"" + event + "\"], \"role\": \"witness\"}");

		assertThat(read("get_person", "person", witness).<String>read("$.events[0].role")).isEqualTo("Witness");
		assertThat(read("get_record", "record", event).<List<String>>read("$.participants[*].person"))
			.containsExactlyInAnyOrder(groom, witness);
	}

	@Test
	void attributesAndLinks() throws Exception {
		String person = person("Егор", "Пробный");

		DocumentContext set = change("set_attribute",
				"{\"record\": \"" + person + "\", \"type\": \"Сословие\", \"value\": \"однодворцы\"}");
		DocumentContext replaced = change("set_attribute",
				"{\"record\": \"" + person + "\", \"type\": \"Сословие\", \"value\": \"крестьяне\"}");
		change("set_attribute", "{\"record\": \"" + person + "\", \"type\": \"Сословие\", \"value\": \"\"}");
		change("add_link", "{\"record\": \"" + person
				+ "\", \"address\": \"https://example.com/1\", \"description\": \"карточка\"}");
		DocumentContext unlinked = change("delete_link",
				"{\"record\": \"" + person + "\", \"address\": \"https://example.com/1\"}");

		assertThat(set.<String>read("$.changes[0].after")).isEqualTo("Сословие: однодворцы");
		assertThat(replaced.<List<Map<String, String>>>read("$.changes")).containsExactly(
				Map.of("field", "attributes", "before", "Сословие: однодворцы", "after", "Сословие: крестьяне"));
		assertThat(unlinked.<String>read("$.changes[0].before")).isEqualTo("https://example.com/1 карточка");
		assertThat(read("get_person", "person", person).<Map<String, Object>>read("$")).doesNotContainKeys("links",
				"attributes");
	}

	@Test
	void newKindsAreNoticed() throws Exception {
		// Gramps remembers it, so every run needs another one
		String slip = "Brith" + System.currentTimeMillis();

		DocumentContext created = change("create_person",
				"{\"givenName\": \"Опечатка\", \"sex\": \"MALE\", \"events\": [{\"type\": \"" + slip + "\"}]}");

		assertThat(created.<List<String>>read("$.warnings")).hasSize(1)
			.allSatisfy((warning) -> assertThat(warning).contains(slip));
	}

	@Test
	void nothingIsLeftAfterFailedCreation() throws Exception {
		assertThat(error("create_person", "{\"givenName\": \"Никто\", \"surname\": \"Неоставшийся\", \"sex\": \"MALE\", "
				+ "\"parents\": \"F9999\"}"))
			.contains("F9999");

		assertThat(read("search_tree", "query", "Неоставшийся").<Integer>read("$.total")).isZero();
	}

	@Test
	void scanIsUploadedByLink() throws Exception {
		String person = person("Егор", "Пробный");
		DocumentContext link = change("create_upload_link", "{\"description\": \"Ревизская сказка, л. 356\", "
				+ "\"date\": \"1782\", \"attachTo\": [\"" + person + "\"]}");
		String address = link.read("$.address");
		byte[] scan = ("\u0089PNG " + System.nanoTime()).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);

		assertThat(link.<String>read("$.command")).contains(address);
		this.mvc.perform(put(address).contentType(MediaType.APPLICATION_JSON).content(scan))
			.andExpect(status().isUnsupportedMediaType());
		DocumentContext uploaded = com.jayway.jsonpath.JsonPath
			.parse(this.mvc.perform(put(address).contentType(MediaType.IMAGE_PNG).content(scan))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
		this.mvc.perform(put(address).contentType(MediaType.IMAGE_PNG).content(scan)).andExpect(status().isNotFound());

		String file = uploaded.read("$.record");
		assertThat(file).matches("O\\d+ Ревизская сказка, л. 356");
		assertThat(uploaded.<List<String>>read("$.alsoChanged")).containsExactly(person);
		assertThat(read("get_person", "person", person).<List<String>>read("$.media")).containsExactly(file);
		DocumentContext read = read("get_record", "record", file);
		assertThat(read.<String>read("$.file")).isEqualTo("image/png");
		assertThat(read.<String>read("$.date")).isEqualTo("1782");

		DocumentContext edited = change("edit_media", "{\"file\": \"" + file + "\", \"description\": \"Скан\"}");
		assertThat(edited.<String>read("$.record")).endsWith(" Скан");
	}

	@Test
	void linkForScanChecksEverythingBeforehand() throws Exception {
		assertThat(error("create_upload_link", "{\"description\": \"Скан\", \"attachTo\": [\"I999999\"]}"))
			.contains("I999999");
		assertThat(error("create_upload_link", "{\"description\": \"Скан\", \"attachTo\": [\"N0003\"]}"))
			.contains("does not have a list");
		assertThat(error("create_upload_link", "{\"description\": \"Скан\", \"date\": \"весна\"}")).contains("весна");
		this.mvc.perform(put("/upload/unknown").contentType(MediaType.IMAGE_PNG).content("x"))
			.andExpect(status().isNotFound());
	}

	@Test
	void editingToolsAreNamedForPeopleAndHaveCard() throws Exception {
		DocumentContext tools = com.jayway.jsonpath.JsonPath
			.parse(listTools(this.token).andReturn().getResponse().getContentAsString());

		List<Map<String, Object>> editing = tools.read("$.result.tools[?(@.annotations.readOnlyHint == false)]");
		assertThat(editing).hasSizeGreaterThan(20).allSatisfy((tool) -> {
			assertThat((String) tool.get("title")).matches("[A-Z][a-z]+ .+").doesNotContain("_");
			if (!"create_upload_link".equals(tool.get("name"))) {
				assertThat(tool.toString()).contains("ui://gramps/change");
			}
		});
		String card = com.jayway.jsonpath.JsonPath.read(
				ask(this.token, "resources/read", "{\"uri\": \"ui://gramps/change\"}").andReturn()
					.getResponse()
					.getContentAsString(),
				"$.result.contents[0].mimeType");
		assertThat(card).isEqualTo("text/html;profile=mcp-app");
	}

	@Test
	void nestedArgumentsAreStrictToo() throws Exception {
		DocumentContext tools = com.jayway.jsonpath.JsonPath
			.parse(listTools(this.token).andReturn().getResponse().getContentAsString());

		DocumentContext event = com.jayway.jsonpath.JsonPath.parse(tools
			.<List<Object>>read("$.result.tools[?(@.name == 'add_event')].inputSchema.properties.event")
			.getFirst());
		assertThat(event.<List<String>>read("$.required")).containsExactly("type");
		assertThat(event.<Boolean>read("$.additionalProperties")).isFalse();
		assertThat(event.<String>read("$.properties.date.description")).contains("about 1733");
		assertThat(error("add_event",
				"{\"record\": \"" + person("Егор", "Пробный") + "\", \"event\": {\"type\": \"Birth\", \"when\": \"1733\"}}"))
			.contains("when");
	}

	private String person(String givenName, String surname) throws Exception {
		return create("create_person",
				"{\"givenName\": \"" + givenName + "\", \"surname\": \"" + surname + "\", \"sex\": \"MALE\"}");
	}

	private String create(String tool, String arguments) throws Exception {
		return change(tool, arguments).read("$.record");
	}

	private DocumentContext change(String tool, String arguments) throws Exception {
		return result(call(this.token, tool, arguments));
	}

	private DocumentContext read(String tool, String argument, String value) throws Exception {
		return result(call(this.token, tool, "{\"" + argument + "\": \"" + value.replace("\"", "\\\"") + "\"}"));
	}

	private static DocumentContext result(DocumentContext answer) {
		assertThat(answer.<Map<String, Object>>read("$")).as(answer.jsonString()).containsKey("result");
		assertThat(answer.<Object>read("$.result.isError")).as(answer.jsonString()).isNotEqualTo(true);
		return com.jayway.jsonpath.JsonPath.parse(answer.<Object>read("$.result.structuredContent"));
	}

	private String error(String tool, String arguments) throws Exception {
		DocumentContext answer = call(this.token, tool, arguments);
		assertThat(answer.<Map<String, Object>>read("$")).as(answer.jsonString()).containsKey("result");
		assertThat(answer.<Boolean>read("$.result.isError")).as(answer.jsonString()).isTrue();
		return answer.read("$.result.content[0].text");
	}

	private static String id(String record) {
		return record.split(" ")[0];
	}

}

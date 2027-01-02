package io.github.nixel2007.gramps.tools;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.DocumentContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "TEST_GRAMPS_URL", matches = ".+")
class CleanupToolsTests extends LiveToolsTest {

	@Test
	void recordsAreDeletedTogether() throws Exception {
		String person = personWith("Лишний", "{\"type\": \"Birth\", \"date\": \"1733\"}");
		String birth = eventsOf(person).getFirst();

		DocumentContext deleted = delete(false, person, birth);

		assertThat(deleted.<String>read("$.action")).isEqualTo("DELETED");
		assertThat(deleted.<List<String>>read("$.deleted")).containsExactly(person, birth);
		assertThat(deleted.<Map<String, Object>>read("$")).doesNotContainKeys("record", "alsoChanged", "unused");
		assertThat(error("get_person", "{\"person\": \"" + id(person) + "\"}")).contains("There is no person");
		assertThat(error("get_record", "{\"record\": \"" + id(birth) + "\"}")).contains("There is no event");
	}

	@Test
	void usedRecordIsDeletedOnlyOnPurpose() throws Exception {
		String person = personWith("Нужный", "{\"type\": \"Birth\", \"date\": \"1733\"}");
		String birth = eventsOf(person).getFirst();

		assertThat(error("delete_records", "{\"records\": [" + quoted(birth) + "]}")).contains(birth)
			.contains(person)
			.contains("evenIfUsed");
		assertThat(eventsOf(person)).containsExactly(birth);

		DocumentContext deleted = delete(true, birth);
		assertThat(deleted.<List<String>>read("$.deleted")).containsExactly(birth);
		assertThat(deleted.<List<String>>read("$.alsoChanged")).containsExactly(person);
		assertThat(read("get_person", "person", person).<Map<String, Object>>read("$")).doesNotContainKey("events");
	}

	@Test
	void whatNobodyUsesAnyMoreIsNamed() throws Exception {
		String person = personWith("Лишний", "{\"type\": \"Birth\", \"date\": \"1733\"}");
		String birth = eventsOf(person).getFirst();
		String note = create("add_note", "{\"text\": \"О лишнем\", \"attachTo\": [" + quoted(person) + "]}");
		String shared = create("add_note", "{\"text\": \"Об обоих\", \"attachTo\": ["
				+ quoted(person, person("Другой", "Пробный")) + "]}");

		DocumentContext deleted = delete(true, person);

		assertThat(deleted.<List<String>>read("$.unused")).containsExactlyInAnyOrder(birth, note)
			.doesNotContain(shared);
	}

	/**
	 * Gramps Web deletes citations together with their source.
	 */
	@Test
	void notesOfCitationsThatGoWithTheSourceAreNamed() throws Exception {
		String source = create("create_source", "{\"title\": \"Лишняя книга\"}");
		String citation = create("create_citation", "{\"source\": \"" + source + "\", \"page\": \"л. 1\"}");
		String note = create("add_note", "{\"text\": \"О листе\", \"attachTo\": [" + quoted(citation) + "]}");

		DocumentContext deleted = delete(true, source);

		assertThat(deleted.<List<String>>read("$.deleted")).contains(source).hasSize(2);
		assertThat(deleted.<List<String>>read("$.unused")).containsExactly(note);
	}

	@Test
	void emptyFamilyGoesWithItsLastPerson() throws Exception {
		String father = person("Иван", "Лишний");
		String family = create("create_family", "{\"father\": \"" + father + "\"}");
		String note = create("add_note", "{\"text\": \"О семье\", \"attachTo\": [" + quoted(family) + "]}");

		DocumentContext deleted = delete(true, father);

		assertThat(deleted.<List<String>>read("$.deleted")).containsExactly(father, family);
		assertThat(deleted.<List<String>>read("$.unused")).containsExactly(note);
	}

	@Test
	void nothingIsDeletedIfOneNameIsWrong() throws Exception {
		String person = person("Иван", "Оставшийся");

		assertThat(error("delete_records", "{\"records\": [" + quoted(person, id(person) + " Пётр") + "]}"))
			.contains("not Пётр");
		assertThat(read("get_person", "person", person).<String>read("$.person")).isEqualTo(person);
	}

	/**
	 * Gramps Web would leave the smaller places with a link to nowhere.
	 */
	@Test
	void placeWithPlacesInItIsNeverDeleted() throws Exception {
		String region = create("create_place", "{\"name\": \"Саратовская губерния\", \"type\": \"Region\"}");
		String village = create("create_place",
				"{\"name\": \"Демкино\", \"type\": \"Village\", \"within\": [{\"place\": \"" + region + "\"}]}");

		assertThat(error("delete_records", "{\"records\": [" + quoted(region) + "], \"evenIfUsed\": true}"))
			.contains(id(village) + " ")
			.contains("edit_place");
		assertThat(delete(false, region, id(village)).<List<String>>read("$.deleted")).hasSize(2);
	}

	@Test
	void duplicateGivesEverythingToThePersonWhoStays() throws Exception {
		String kept = personWith("Пробный", "{\"type\": \"Birth\", \"date\": \"1733\"}");
		String duplicate = personWith("Пробник", "{\"type\": \"Death\", \"date\": \"1801\"}");
		String birth = eventsOf(kept).getFirst();
		String death = eventsOf(duplicate).getFirst();
		String family = create("create_family", "{\"father\": \"" + duplicate + "\"}");

		DocumentContext merged = merge(kept, duplicate);

		assertThat(merged.<String>read("$.action")).isEqualTo("MERGED");
		assertThat(merged.<String>read("$.record")).isEqualTo(kept);
		assertThat(merged.<String>read("$.link")).endsWith("/person/" + id(kept));
		assertThat(merged.<List<String>>read("$.deleted")).containsExactly(duplicate);
		assertThat(merged.<List<String>>read("$.changes[?(@.field == 'otherNames')].after"))
			.containsExactly("Егор Пробник (Birth Name)");
		assertThat(merged.<List<String>>read("$.changes[?(@.field == 'events')].after"))
			.singleElement()
			.asString()
			.startsWith(death);
		assertThat(merged.<List<String>>read("$.changes[?(@.field == 'families')].after"))
			.singleElement()
			.asString()
			.startsWith(id(family));
		assertThat(eventsOf(kept)).containsExactly(birth, death);
		assertThat(read("get_family", "family", id(family)).<String>read("$.father.person")).isEqualTo(kept);
		assertThat(error("get_person", "{\"person\": \"" + id(duplicate) + "\"}")).contains("There is no person");
	}

	@Test
	void familiesOfDuplicatesWithTheSameWifeAreMergedToo() throws Exception {
		String kept = person("Егор", "Пробный");
		String duplicate = person("Егор", "Пробный");
		String wife = create("create_person", "{\"givenName\": \"Анна\", \"sex\": \"FEMALE\"}");
		String child = person("Пётр", "Пробный");
		String family = create("create_family", "{\"father\": \"" + kept + "\", \"mother\": \"" + wife + "\"}");
		String second = create("create_family",
				"{\"father\": \"" + duplicate + "\", \"mother\": \"" + wife + "\", \"children\": [\"" + child + "\"]}");

		DocumentContext merged = merge(kept, duplicate);

		assertThat(merged.<List<String>>read("$.deleted")).hasSize(2).contains(duplicate).anySatisfy((record) -> {
			assertThat(List.of(id(family), id(second))).contains(id(record));
			assertThat(record).endsWith("Егор Пробный & Анна");
		});
		assertThat(read("get_person", "person", kept).<List<String>>read("$.families[*].children[*].person"))
			.containsExactly(child);
	}

	@Test
	void familiesAreMergedOnlyIfTheyHaveTheSameParents() throws Exception {
		String father = person("Егор", "Пробный");
		String mother = create("create_person", "{\"givenName\": \"Анна\", \"sex\": \"FEMALE\"}");
		String kept = create("create_family", "{\"father\": \"" + father + "\"}");
		String other = create("create_family", "{\"father\": \"" + person("Иван", "Пробный") + "\"}");
		String same = create("create_family", "{\"father\": \"" + father + "\", \"mother\": \"" + mother + "\"}");

		assertThat(error("merge_records", merging(kept, other))).contains("Иван Пробный").contains("Merge the people");

		DocumentContext merged = merge(kept, same);
		assertThat(merged.<List<String>>read("$.deleted")).containsExactly(same);
		assertThat(read("get_family", "family", id(kept)).<String>read("$.mother.person")).isEqualTo(mother);
	}

	@Test
	void eventsMoveToThePlaceThatStays() throws Exception {
		String kept = create("create_place", "{\"name\": \"Демкино\", \"type\": \"Village\"}");
		String duplicate = create("create_place", "{\"name\": \"Дёмкино\", \"type\": \"Village\"}");
		String person = personWith("Пробный", "{\"type\": \"Birth\", \"place\": \"" + duplicate + "\"}");

		DocumentContext merged = merge(kept, duplicate);

		assertThat(merged.<List<String>>read("$.deleted")).containsExactly(duplicate);
		assertThat(read("get_person", "person", person).<String>read("$.events[0].place")).isEqualTo("Демкино");
	}

	@Test
	void onlyDuplicatesAreMerged() throws Exception {
		String person = person("Егор", "Пробный");
		String wife = create("create_person", "{\"givenName\": \"Анна\", \"sex\": \"FEMALE\"}");
		String place = create("create_place", "{\"name\": \"Демкино\", \"type\": \"Village\"}");
		create("create_family", "{\"father\": \"" + person + "\", \"mother\": \"" + wife + "\"}");

		assertThat(error("merge_records", merging(person, person))).contains("the same record");
		assertThat(error("merge_records", merging(person, place))).contains("a person").contains("a place");
		assertThat(error("merge_records", merging(person, wife))).contains("Spouses cannot be merged");
		assertThat(read("get_person", "person", wife).<String>read("$.person")).isEqualTo(wife);
	}

	@Test
	void duplicatesAreFoundByNamesAndDates() throws Exception {
		String surname = surname();
		String person = personNamed("Фёдор Петрович", surname, "MALE", "1733");
		String misspelled = personNamed("Федор Петров", surname + "ъ", "MALE", "about 1734");
		personNamed("Фёдор Иванович", surname, "MALE", "1733");
		personNamed("Фёдор Петрович", surname, "MALE", "1799");
		personNamed("Фёдор Петрович", surname, "FEMALE", "1733");

		DocumentContext found = read("find_duplicates", "person", person);

		assertThat(found.<Integer>read("$.total")).isEqualTo(1);
		assertThat(found.<String>read("$.pairs[0].first.person")).isEqualTo(person);
		assertThat(found.<String>read("$.pairs[0].first.birth")).isEqualTo("1733");
		assertThat(found.<String>read("$.pairs[0].second.person")).isEqualTo(misspelled);
		assertThat(found.<List<String>>read("$.pairs[0].reasons")).hasSizeGreaterThanOrEqualTo(2);
	}

	/**
	 * In a big family there are too many people with the same name and nothing else known.
	 */
	@Test
	void wholeTreeIsSearchedForLikelyPairsOnly() throws Exception {
		String surname = surname();
		String person = personNamed("Фёдор", surname, "MALE", "1733");
		String second = personNamed("Фёдор", surname, "MALE", "1733");
		String undated = person("Фёдор", surname);

		List<Map<String, Map<String, String>>> pairs = new ArrayList<>();
		int total;
		int page = 1;
		do {
			DocumentContext found = change("find_duplicates", "{\"page\": " + page + "}");
			assertThat(found.<Integer>read("$.page")).isEqualTo(page++);
			total = found.read("$.total");
			pairs.addAll(found.<List<Map<String, Map<String, String>>>>read("$.pairs[*]['first', 'second']"));
		}
		while (pairs.size() < total);

		assertThat(pairs).extracting((pair) -> Set.of(pair.get("first").get("person"), pair.get("second").get("person")))
			.doesNotHaveDuplicates()
			.contains(Set.of(person, second))
			.noneMatch((pair) -> pair.contains(undated));
		assertThat(read("find_duplicates", "person", person).<List<String>>read("$.pairs[*].second.person"))
			.hasSize(2)
			.contains(undated);
	}

	private String personWith(String surname, String event) throws Exception {
		return create("create_person",
				"{\"givenName\": \"Егор\", \"surname\": \"" + surname + "\", \"sex\": \"MALE\", \"events\": [" + event
						+ "]}");
	}

	private String personNamed(String givenName, String surname, String sex, String birth) throws Exception {
		return create("create_person", "{\"givenName\": \"" + givenName + "\", \"surname\": \"" + surname
				+ "\", \"sex\": \"" + sex + "\", \"events\": [{\"type\": \"Birth\", \"date\": \"" + birth + "\"}]}");
	}

	/**
	 * The tests share one tree, so each needs its own people.
	 */
	private static String surname() {
		return "Пробный" + UUID.randomUUID().toString().replaceAll("[^a-f]", "");
	}

	private DocumentContext delete(boolean evenIfUsed, String... records) throws Exception {
		return change("delete_records", "{\"records\": [" + quoted(records) + "], \"evenIfUsed\": " + evenIfUsed + "}");
	}

	private DocumentContext merge(String kept, String duplicate) throws Exception {
		return change("merge_records", merging(kept, duplicate));
	}

	private static String merging(String kept, String duplicate) {
		return "{\"keep\": " + quoted(kept) + ", \"duplicate\": " + quoted(duplicate) + "}";
	}

}

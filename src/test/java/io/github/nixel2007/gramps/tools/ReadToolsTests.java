package io.github.nixel2007.gramps.tools;

import com.jayway.jsonpath.DocumentContext;
import io.github.nixel2007.gramps.FakeGrampsTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Every record comes as its ID together with its name, and the same text is taken back as
 * an argument.
 */
class ReadToolsTests extends FakeGrampsTest {

	private static final String LEWIS = "I0044 Lewis Anderson Garner von Zieliński Sr";

	private String token;

	@BeforeEach
	void connect() throws Exception {
		this.token = connectedAgent();
	}

	@Test
	void toolsAreNamedForPeople() throws Exception {
		String tools = listTools(this.token).andReturn().getResponse().getContentAsString();

		assertThat(com.jayway.jsonpath.JsonPath.<java.util.List<String>>read(tools,
				"$.result.tools[?(@.annotations.readOnlyHint == true)].title"))
			.containsExactlyInAnyOrder("Search the tree", "Read a person", "Read a family", "Read a record",
					"Find duplicates", "Read the history", "Look at a media file",
					"Create a link to download a file");
	}

	@Test
	void personHasEventsWithSources() throws Exception {
		lewisIsInTheTree();

		DocumentContext lewis = call("get_person", "{\"person\": \"I0044\"}");

		assertThat(lewis.<String>read("$.person")).isEqualTo(LEWIS);
		assertThat(lewis.<String>read("$.sex")).isEqualTo("male");
		assertThat(lewis.<String>read("$.events[0].event")).isEqualTo("E1656 Birth");
		assertThat(lewis.<String>read("$.events[0].date")).isEqualTo("1855-06-21");
		assertThat(lewis.<String>read("$.events[0].place")).isEqualTo("Great Falls, MT, USA");
		assertThat(lewis.<java.util.List<String>>read("$.events[0].sources")).containsExactly(
				"C0000 Baptize registry 1850 - 1867 Great Falls Church", "C2844 All possible citations, page 17");
		assertThat(lewis.<java.util.List<String>>read("$.sources")).containsExactly("C0974 Import from test2.ged",
				"C0975 Baptize registry 1850 - 1867 Great Falls Church", "C2828 All possible citations, page 01");
	}

	@Test
	void personHasRelativesWithNames() throws Exception {
		lewisIsInTheTree();

		DocumentContext lewis = call("get_person", "{\"person\": \"I0044\"}");

		assertThat(lewis.<String>read("$.parents[0].father.person")).startsWith("I0106 ").contains("Garner");
		assertThat(lewis.<String>read("$.parents[0].mother.person")).startsWith("I0107 ");
		assertThat(lewis.<java.util.List<String>>read("$.parents[0].siblings[*].person")).hasSize(11)
			.doesNotContain(LEWIS);
		assertThat(lewis.<String>read("$.families[0].family")).startsWith("F0017 ").contains(" & ");
		assertThat(lewis.<String>read("$.families[0].spouse.person")).isEqualTo("I0045 Luella Jacques Martel");
		assertThat(lewis.<String>read("$.families[0].marriage")).isEqualTo("1875-04-01, Paragould, Greene, AR, USA");
		assertThat(lewis.<java.util.List<String>>read("$.families[0].children[*].person")).hasSize(8)
			.contains("I0046 Eugene Stanley Garner");
		assertThat(lewis.<String>read("$.families[0].children[0].birth")).isEqualTo("1895-12-01, Portsmouth, OH, USA");
	}

	@Test
	void personHasShortNotesAndNamesOfFiles() throws Exception {
		lewisIsInTheTree();

		DocumentContext lewis = call("get_person", "{\"person\": \"I0044\"}");

		assertThat(lewis.<String>read("$.notes[0].note")).startsWith("N0003 We have committed");
		assertThat(lewis.<String>read("$.notes[0].type")).isEqualTo("Person Note");
		assertThat(lewis.<String>read("$.notes[0].note").length()).isLessThan(120);
		assertThat(lewis.<java.util.List<String>>read("$.media")).contains("O0008 654px-Aksel_Andersson");
		assertThat(lewis.<java.util.List<String>>read("$.links")).containsExactly("http://www.gramps-project.org/");
		assertThat(lewis.<java.util.List<String>>read("$.attributes")).contains("Nickname: Big Louie");
	}

	@Test
	void nameNextToIdIsChecked() throws Exception {
		lewisIsInTheTree();

		assertThat(call("get_person", "{\"person\": \"I0044 Lewis Garner\"}").<String>read("$.person"))
			.isEqualTo(LEWIS);
		assertThat(call("get_person", "{\"person\": \"" + LEWIS + "\"}").<String>read("$.person")).isEqualTo(LEWIS);
		assertThat(error("get_person", "{\"person\": \"I0044 Eugene Garner\"}"))
			.isEqualTo("I0044 is Lewis Anderson Garner von Zieliński Sr, not Eugene Garner. "
					+ "Check the ID, for example with search_tree.");
	}

	@Test
	void kindOfAnotherNameIsNotAName() throws Exception {
		lewisIsInTheTree();

		assertThat(call("get_person", "{\"person\": \"I0044\"}").<java.util.List<String>>read("$.otherNames"))
			.anyMatch((name) -> name.endsWith("(Other Name)"));
		assertThat(error("get_person", "{\"person\": \"I0044 Lewis Other\"}")).contains("not Lewis Other");
	}

	@Test
	void nameOfOtherRecordsIsCheckedToo() throws Exception {
		GRAMPS.answer("/events/?gramps_id=E1656", "event-E1656.json");
		GRAMPS.answer("/citations/", "citations-of-I0044.json");

		assertThat(call("get_record", "{\"record\": \"E1656 Birth\"}").<String>read("$.kind")).isEqualTo("Birth");
		assertThat(error("get_record", "{\"record\": \"E1656 Marriage\"}")).startsWith("E1656 is Birth");
	}

	/**
	 * Archive files and church books often differ only in numbers.
	 */
	@Test
	void numbersInTheNameAreCheckedToo() throws Exception {
		GRAMPS.answer("/sources/?gramps_id=S0000", "source-S0000.json");
		GRAMPS.answer("/citations/", "citations-of-I0044.json");

		assertThat(call("get_record", "{\"record\": \"S0000 Baptize registry 1850 - 1867\"}").<String>read("$.type"))
			.isEqualTo("SOURCE");
		assertThat(error("get_record", "{\"record\": \"S0000 Baptize registry 1900 - 1910\"}"))
			.startsWith("S0000 is Baptize registry 1850 - 1867 Great Falls Church, not");
	}

	@Test
	void unknownRecordIsNamedInTheError() throws Exception {
		assertThat(error("get_person", "{\"person\": \"I9999\"}")).startsWith("There is no person I9999 in the tree.");
		assertThat(error("get_person", "{\"person\": \"Lewis Garner\"}"))
			.startsWith("There is no person Lewis in the tree.")
			.contains("search_tree");
	}

	/**
	 * Everybody may set up their own format of IDs in Gramps.
	 */
	@Test
	void idCanHaveAnyFormat() throws Exception {
		GRAMPS.answer("/people/?gramps_id=PER/44-a", "person-I0044.json");
		GRAMPS.answer("/sources/?gramps_id=BOOK7", "source-S0000.json");
		GRAMPS.answer("/citations/", "citations-of-I0044.json");

		assertThat(call("get_person", "{\"person\": \"PER/44-a Lewis Garner\"}").<String>read("$.person"))
			.isEqualTo(LEWIS);
		assertThat(call("get_record", "{\"record\": \"BOOK7\", \"type\": \"SOURCE\"}").<String>read("$.type"))
			.isEqualTo("SOURCE");
		assertThat(error("get_record", "{\"record\": \"BOOK7\"}")).contains("type");
	}

	@Test
	void refusedAccessTokenIsReplacedDuringTheCall() throws Exception {
		lewisIsInTheTree();
		GRAMPS.endAccessTokens();

		assertThat(call("get_person", "{\"person\": \"I0044\"}").<String>read("$.person")).isEqualTo(LEWIS);
	}

	@Test
	void newKeyOfGrampsMeansNewSignIn() throws Exception {
		lewisIsInTheTree();
		GRAMPS.changeKey();

		assertThat(error("get_person", "{\"person\": \"I0044\"}")).contains("Connect this server again");
		listTools(this.token).andExpect(status().isUnauthorized());
	}

	@Test
	void familyHasParentsAndChildren() throws Exception {
		GRAMPS.answer("/families/?gramps_id=F0017", "family-F0017.json");
		GRAMPS.answer("/citations/", "citations-of-I0044.json");

		DocumentContext family = call("get_family", "{\"family\": \"F0017 Lewis Garner\"}");

		assertThat(family.<String>read("$.father.person")).isEqualTo(LEWIS);
		assertThat(family.<String>read("$.mother.person")).isEqualTo("I0045 Luella Jacques Martel");
		assertThat(family.<String>read("$.relationship")).isEqualTo("Married");
		assertThat(family.<java.util.List<String>>read("$.children[*].person")).hasSize(8);
		assertThat(family.<String>read("$.events[0].event")).isEqualTo("E2815 Marriage");
	}

	@Test
	void eventHasParticipants() throws Exception {
		GRAMPS.answer("/events/?gramps_id=E1656", "event-E1656.json");
		GRAMPS.answer("/citations/", "citations-of-I0044.json");

		DocumentContext event = call("get_record", "{\"record\": \"E1656\"}");

		assertThat(event.<String>read("$.type")).isEqualTo("EVENT");
		assertThat(event.<String>read("$.date")).isEqualTo("1855-06-21");
		assertThat(event.<String>read("$.place")).isEqualTo("Great Falls, MT, USA");
		assertThat(event.<String>read("$.participants[0].person")).isEqualTo(LEWIS);
		assertThat(event.<String>read("$.participants[0].role")).isEqualTo("Primary");
	}

	@Test
	void citationNamesItsSourceAndWhoUsesIt() throws Exception {
		GRAMPS.answer("/citations/?gramps_id=C0000", "citation-C0000.json");

		DocumentContext citation = call("get_record", "{\"record\": \"C0000\"}");

		assertThat(citation.<String>read("$.record")).isEqualTo("C0000 Baptize registry 1850 - 1867 Great Falls Church");
		assertThat(citation.<String>read("$.source"))
			.isEqualTo("S0000 Baptize registry 1850 - 1867 Great Falls Church");
		assertThat(citation.<String>read("$.confidence")).isEqualTo("High");
		assertThat(citation.<java.util.List<String>>read("$.usedIn"))
			.anySatisfy((user) -> assertThat(user).contains("Birth - Garner von Zieliński"));
	}

	@Test
	void everythingThatUsesRecordHasId() throws Exception {
		GRAMPS.answer("/places/?gramps_id=P0978", "place-P0978.json");

		DocumentContext place = call("get_record", "{\"record\": \"P0978\"}");
		DocumentContext last = call("get_record", "{\"record\": \"P0978\", \"usedInPage\": 4}");

		assertThat(place.<Integer>read("$.usedInTotal")).isEqualTo(160);
		assertThat(place.<java.util.List<String>>read("$.usedIn")).hasSize(50)
			.startsWith("E0074 Birth - Garner, Margaret Ann", "E0075 Death - Garner, Margaret Ann");
		assertThat(last.<java.util.List<String>>read("$.usedIn")).hasSize(10)
			.allSatisfy((event) -> assertThat(event).matches("E\\d+ .+"));
	}

	@Test
	void otherRecordsAreReadToo() throws Exception {
		GRAMPS.answer("/places/?gramps_id=P0001", "place-P0001.json");
		GRAMPS.answer("/sources/?gramps_id=S0000", "source-S0000.json");
		GRAMPS.answer("/notes/?gramps_id=N0003", "note-N0003.json");

		DocumentContext place = call("get_record", "{\"record\": \"P0001\"}");
		DocumentContext source = call("get_record", "{\"record\": \"S0000\"}");
		DocumentContext note = call("get_record", "{\"record\": \"N0003\"}");

		assertThat(place.<String>read("$.record")).isEqualTo("P0001 WV, USA");
		assertThat(place.<java.util.List<String>>read("$.partOf")).containsExactly("P0957 USA");
		assertThat(source.<String>read("$.author")).isEqualTo("Priests of Great Falls Church 1850 - 1867");
		assertThat(source.<java.util.List<String>>read("$.usedIn"))
			.contains("C0975 Baptize registry 1850 - 1867 Great Falls Church");
		assertThat(note.<String>read("$.text")).hasSizeGreaterThan(200);
		assertThat(note.<java.util.List<String>>read("$.usedIn")).containsExactly(LEWIS);
	}

	@Test
	void searchNamesWhatItFinds() throws Exception {
		GRAMPS.answer("/search/?query=Garner&type=person&page=2", "search-garner.json", 312);
		GRAMPS.answer("/search/?query=great falls", "search-all-types.json", 4);

		DocumentContext people = call("search_tree", "{\"query\": \"Garner\", \"type\": \"PERSON\", \"page\": 2}");
		DocumentContext all = call("search_tree", "{\"query\": \"great falls\"}");

		assertThat(people.<Integer>read("$.total")).isEqualTo(312);
		assertThat(people.<java.util.List<String>>read("$.found[*].record")).contains("I0184 Cecilia Garner");
		assertThat(all.<java.util.List<String>>read("$.found[*].record")).contains(
				"P1435 Great Falls, MT, USA", "R0000 Public Library Great Falls",
				"S0000 Baptize registry 1850 - 1867 Great Falls Church");
		assertThat(all.<java.util.List<String>>read("$.found[*].type")).containsExactly("note", "place", "repository",
				"source");
	}

	@Test
	void unknownArgumentIsRefused() throws Exception {
		assertThat(error("get_person", "{\"person\": \"I0044\", \"handle\": \"x\"}")).contains("handle");
	}

	private void lewisIsInTheTree() {
		GRAMPS.answer("/people/?gramps_id=I0044", "person-I0044.json");
		GRAMPS.answer("/citations/", "citations-of-I0044.json");
	}

	private DocumentContext call(String tool, String arguments) throws Exception {
		DocumentContext answer = call(this.token, tool, arguments);
		assertThat(answer.<Object>read("$.result.isError")).as(answer.jsonString()).isNotEqualTo(true);
		return com.jayway.jsonpath.JsonPath.parse(answer.<Object>read("$.result.structuredContent"));
	}

	private String error(String tool, String arguments) throws Exception {
		DocumentContext answer = call(this.token, tool, arguments);
		assertThat(answer.<Object>read("$.result.isError")).as(answer.jsonString()).isEqualTo(true);
		return answer.read("$.result.content[0].text");
	}

}

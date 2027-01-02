package io.github.nixel2007.gramps.tools;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import io.github.nixel2007.gramps.ServerTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Edits go to a real Gramps Web, because only it knows which records it accepts. Every
 * test makes its own records: see "Development" in the README.
 */
@EnabledIfEnvironmentVariable(named = "TEST_GRAMPS_URL", matches = ".+")
abstract class LiveToolsTest extends ServerTest {

	protected String token;

	@DynamicPropertySource
	static void liveGramps(DynamicPropertyRegistry registry) {
		registry.add("app.gramps-url", () -> System.getenv("TEST_GRAMPS_URL"));
	}

	@BeforeEach
	void connect() throws Exception {
		this.token = connectedAgent();
	}

	protected String person(String givenName, String surname) throws Exception {
		return create("create_person",
				"{\"givenName\": \"" + givenName + "\", \"surname\": \"" + surname + "\", \"sex\": \"MALE\"}");
	}

	protected String create(String tool, String arguments) throws Exception {
		return change(tool, arguments).read("$.record");
	}

	protected DocumentContext change(String tool, String arguments) throws Exception {
		return result(call(this.token, tool, arguments));
	}

	protected DocumentContext read(String tool, String argument, String value) throws Exception {
		return result(call(this.token, tool, "{\"" + argument + "\": " + quoted(value) + "}"));
	}

	protected static String quoted(String... texts) {
		return Stream.of(texts)
			.map((text) -> "\"" + text.replace("\"", "\\\"") + "\"")
			.collect(Collectors.joining(", "));
	}

	private static DocumentContext result(DocumentContext answer) {
		assertThat(answer.<Map<String, Object>>read("$")).as(answer.jsonString()).containsKey("result");
		assertThat(answer.<Object>read("$.result.isError")).as(answer.jsonString()).isNotEqualTo(true);
		return JsonPath.parse(answer.<Object>read("$.result.structuredContent"));
	}

	protected String error(String tool, String arguments) throws Exception {
		DocumentContext answer = call(this.token, tool, arguments);
		assertThat(answer.<Map<String, Object>>read("$")).as(answer.jsonString()).containsKey("result");
		assertThat(answer.<Boolean>read("$.result.isError")).as(answer.jsonString()).isTrue();
		return answer.read("$.result.content[0].text");
	}

	/**
	 * @return the events of a person as the tools call them
	 */
	protected List<String> eventsOf(String person) throws Exception {
		return read("get_person", "person", person).read("$.events[*].event");
	}

	protected static String id(String record) {
		return record.split(" ")[0];
	}

}

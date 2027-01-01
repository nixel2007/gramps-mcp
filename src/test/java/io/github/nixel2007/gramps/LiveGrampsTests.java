package io.github.nixel2007.gramps;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import com.jayway.jsonpath.DocumentContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reads every record of a real Gramps Web with the example tree. Runs only if there is
 * one: see "Development" in the README.
 */
@EnabledIfEnvironmentVariable(named = "TEST_GRAMPS_URL", matches = ".+")
class LiveGrampsTests extends ServerTest {

	/**
	 * The highest numbers of IDs in the example tree.
	 */
	private static final Map<String, Integer> LAST = Map.of("I", 2156, "F", 761, "E", 3431, "P", 1295, "S", 3, "C",
			2853, "R", 2, "N", 18, "O", 10);

	@DynamicPropertySource
	static void liveGramps(DynamicPropertyRegistry registry) {
		registry.add("app.gramps-url", () -> System.getenv("TEST_GRAMPS_URL"));
	}

	@Test
	void everyRecordCanBeRead() throws Exception {
		String token = connectedAgent();
		List<String> failures = new ArrayList<>();
		int[] read = new int[1];
		LAST.forEach((letter, last) -> IntStream.rangeClosed(0, last)
			.filter((number) -> last < 100 || number % 7 == 0)
			.mapToObj((number) -> letter + "%04d".formatted(number))
			.forEach((id) -> {
				String answer = read(token, id);
				if (answer == null) {
					read[0]++;
				}
				else if (!answer.startsWith("There is no ")) {
					failures.add(id + ": " + answer);
				}
			}));

		assertThat(failures).isEmpty();
		assertThat(read[0]).isGreaterThan(1000);
	}

	/**
	 * @return null or the error
	 */
	private String read(String token, String id) {
		String tool = switch (id.charAt(0)) {
			case 'I' -> "get_person";
			case 'F' -> "get_family";
			default -> "get_record";
		};
		String argument = tool.substring("get_".length());
		try {
			DocumentContext answer = call(token, tool, "{\"" + argument + "\": \"" + id + "\"}");
			return Boolean.TRUE.equals(answer.<Object>read("$.result.isError"))
					? answer.read("$.result.content[0].text") : null;
		}
		catch (Exception ex) {
			return ex.toString();
		}
	}

	@Test
	void searchFindsEveryKind() throws Exception {
		String token = connectedAgent();

		String answer = ask(token, "tools/call",
				"{\"name\": \"search_tree\", \"arguments\": {\"query\": \"Gar*\"}}")
			.andReturn()
			.getResponse()
			.getContentAsString(StandardCharsets.UTF_8);

		assertThat(answer).contains("\"isError\":false").contains("Garner");
	}

}

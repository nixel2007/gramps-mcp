package io.github.nixel2007.gramps.tools;

import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import io.github.nixel2007.gramps.FakeGrampsTest;
import org.junit.jupiter.api.Test;

import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@TestPropertySource(properties = "app.cards=false")
class CardsOffTests extends FakeGrampsTest {

	@Test
	void thereAreNoCards() throws Exception {
		String token = connectedAgent();

		DocumentContext tools = JsonPath.parse(listTools(token).andReturn().getResponse().getContentAsString());
		String resources = ask(token, "resources/list", "{}").andReturn().getResponse().getContentAsString();

		assertThat(tools.<List<Map<String, Object>>>read("$.result.tools")).hasSizeGreaterThan(20)
			.allSatisfy((tool) -> assertThat(tool).doesNotContainKey("_meta"));
		assertThat(resources).doesNotContain("ui://");
	}

}

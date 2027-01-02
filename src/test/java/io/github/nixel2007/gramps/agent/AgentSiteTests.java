package io.github.nixel2007.gramps.agent;

import java.net.URI;

import com.jayway.jsonpath.JsonPath;
import io.github.nixel2007.gramps.FakeGramps;
import io.github.nixel2007.gramps.FakeGrampsTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.client.metadata.InvalidClientMetadataException;
import org.springframework.web.client.ResourceAccessException;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The site of an agent is needed to connect it and never after that.
 */
class AgentSiteTests extends FakeGrampsTest {

	@Autowired
	private Agents agents;

	private TestAgent claude;

	private String tokens;

	@BeforeEach
	void connect() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		this.claude = TestAgent.claude(this.mvc);
		this.tokens = this.claude.connectAndGetTokens(this.person);
	}

	@Test
	void connectedAgentWorksWhenItsSiteDoesNotAnswer() throws Exception {
		siteFails(new ResourceAccessException("The agent's site does not answer"));

		listTools(accessToken(this.tokens)).andExpect(status().isOk());
		listTools(accessToken(this.claude.refreshed(this.tokens))).andExpect(status().isOk());
	}

	@Test
	void connectedAgentWorksWhenItsDocumentIsGone() throws Exception {
		siteFails(new InvalidClientMetadataException("No document", TestAgent.CLAUDE));

		listTools(accessToken(this.tokens)).andExpect(status().isOk());
		listTools(accessToken(this.claude.refreshed(this.tokens))).andExpect(status().isOk());
	}

	/**
	 * For Spring it is a stranger, who has to sign in first.
	 */
	@Test
	void refreshWithoutClientIdIsRefused() throws Exception {
		new TestAgent(this.mvc, "", TestAgent.CALLBACK).refresh(this.tokens).andExpect(redirectedUrl("/login"));
	}

	@Test
	void anotherAgentCannotUseTheRefreshToken() throws Exception {
		new TestAgent(this.mvc, "https://example.com/agent", TestAgent.CALLBACK).refresh(this.tokens)
			.andExpect(status().is4xxClientError());

		listTools(accessToken(this.tokens)).andExpect(status().isOk());
	}

	private void siteFails(Exception failure) throws Exception {
		// As after a restart
		this.agents.forget();
		given(this.documents.resolve(URI.create(TestAgent.CLAUDE))).willThrow(failure);
	}

	private static String accessToken(String tokens) {
		return JsonPath.read(tokens, "$.access_token");
	}

}

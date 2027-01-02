package io.github.nixel2007.gramps;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import io.github.nixel2007.gramps.agent.TestAgent;
import org.junit.jupiter.api.BeforeEach;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.client.metadata.ClientIdMetadataDocumentResolver;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * The whole server as a browser and an agent see it.
 */
@SpringBootTest(properties = { "app.public-url=http://localhost", "app.secret=test-secret-1234567890-1234567890",
		"app.data-dir=${java.io.tmpdir}/gramps-mcp-test-${random.uuid}" })
@AutoConfigureMockMvc
public abstract class ServerTest {

	@Autowired
	protected MockMvc mvc;

	/**
	 * Stands in for the web where agents publish their documents.
	 */
	@MockitoBean
	protected ClientIdMetadataDocumentResolver documents;

	protected final RequestPostProcessor person = browser();

	/**
	 * Like a real browser, it starts a new session when the server has ended the old one.
	 */
	protected static RequestPostProcessor browser() {
		AtomicReference<MockHttpSession> session = new AtomicReference<>(new MockHttpSession());
		return (request) -> {
			request.setSession(
					session.updateAndGet((current) -> current.isInvalid() ? new MockHttpSession() : current));
			return request;
		};
	}

	@BeforeEach
	void claudePublishesItsDocument() throws Exception {
		given(this.documents.resolve(URI.create(TestAgent.CLAUDE))).willReturn(TestAgent.claudeDocument());
	}

	protected ResultActions open(String address) throws Exception {
		return open(address, this.person);
	}

	protected ResultActions open(String address, RequestPostProcessor browser) throws Exception {
		return this.mvc.perform(get(URI.create(address)).accept(MediaType.TEXT_HTML).with(browser));
	}

	protected ResultActions signIn(String username, String password) throws Exception {
		return signIn(username, password, this.person);
	}

	protected ResultActions signIn(String username, String password, RequestPostProcessor browser) throws Exception {
		return this.mvc.perform(post("/login").with(browser)
			.with(csrf())
			.param("username", username)
			.param("password", password));
	}

	protected String connectedAgent() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		return TestAgent.claude(this.mvc).connect(this.person);
	}

	protected ResultActions ask(String token, String method, String params) throws Exception {
		return this.mvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.content("{\"jsonrpc\": \"2.0\", \"id\": 1, \"method\": \"" + method + "\", \"params\": " + params + "}"));
	}

	protected ResultActions listTools(String token) throws Exception {
		return ask(token, "tools/list", "{}");
	}

	/**
	 * @return the whole answer: structured content or an error is under {@code $.result}
	 */
	protected DocumentContext call(String token, String tool, String arguments) throws Exception {
		return JsonPath
			.parse(ask(token, "tools/call", "{\"name\": \"" + tool + "\", \"arguments\": " + arguments + "}")
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8));
	}

}

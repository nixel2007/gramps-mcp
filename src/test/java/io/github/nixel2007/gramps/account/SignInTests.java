package io.github.nixel2007.gramps.account;

import com.jayway.jsonpath.JsonPath;
import io.github.nixel2007.gramps.FakeGramps;
import io.github.nixel2007.gramps.FakeGrampsTest;
import io.github.nixel2007.gramps.agent.TestAgent;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * People sign in with their Gramps Web accounts.
 */
class SignInTests extends FakeGrampsTest {

	@Autowired
	private GrampsAccounts accounts;

	@Autowired
	private OAuth2AuthorizationService authorizations;

	@Test
	void closedPageAsksForGrampsAccountAndThenOpens() throws Exception {
		open("/").andExpect(redirectedUrl("/login"));
		open("/login").andExpect(status().isOk())
			.andExpect(header().string("X-Frame-Options", "DENY"))
			.andExpect(content().string(allOf(containsString("type=\"password\""), containsString("name=\"_csrf\""),
					containsString("Gramps"), not(containsString("Wrong user name")))));

		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD).andExpect(status().is3xxRedirection());

		open("/").andExpect(status().isOk())
			.andExpect(content()
				.string(allOf(containsString(FakeGramps.USERNAME), containsString("http://localhost/mcp"))));
	}

	@Test
	void wrongPasswordOpensNothing() throws Exception {
		signIn(FakeGramps.USERNAME, "guess").andExpect(redirectedUrl("/login?error"));

		open("/login?error").andExpect(content().string(containsString("Wrong user name or password")));
		open("/").andExpect(redirectedUrl("/login"));
	}

	@Test
	void busyGrampsIsNotWrongPassword() throws Exception {
		GRAMPS.refuseNextTokens(100);

		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD).andExpect(redirectedUrl("/login?unavailable"));

		open("/login?unavailable").andExpect(content().string(containsString("Gramps Web does not answer")));
	}

	@Test
	void formOfAnotherSiteCannotSignIn() throws Exception {
		this.mvc
			.perform(post("/login").with(this.person)
				.param("username", FakeGramps.USERNAME)
				.param("password", FakeGramps.PASSWORD))
			.andExpect(status().isForbidden());
	}

	@Test
	void agentIsConnectedAfterSignInAndConfirmation() throws Exception {
		TestAgent claude = TestAgent.claude(this.mvc);
		String request = claude.authorizeUri().build().encode().toUriString();
		assertThat(TestAgent.redirect(open(request))).endsWith("/login");
		assertThat(TestAgent.redirect(signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD)))
			.contains("/oauth2/authorize?");

		String tokens = claude.connectAndGetTokens(this.person);

		listTools(accessToken(tokens)).andExpect(status().isOk());
		listTools(accessToken(claude.refreshed(tokens))).andExpect(status().isOk());
	}

	@Test
	void agentWithoutTokenIsToldWhereToSignIn() throws Exception {
		listTools("no-such-token").andExpect(status().isUnauthorized())
			.andExpect(header().string("WWW-Authenticate", containsString("resource_metadata")));
	}

	@Test
	void accessTokenIsKeptForSeveralRequests() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);

		GRAMPS.requests().clear();

		String token = this.accounts.accessToken(FakeGramps.USERNAME);

		assertThat(this.accounts.accessToken(FakeGramps.USERNAME)).isEqualTo(token);
		assertThat(GRAMPS.requests()).doesNotContain("/token/refresh/");
	}

	@Test
	void expiredAccessTokenIsReplaced() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		String token = this.accounts.accessToken(FakeGramps.USERNAME);

		this.accounts.forgetAccessTokens();

		assertThat(this.accounts.accessToken(FakeGramps.USERNAME)).startsWith("access-token-").isNotEqualTo(token);
	}

	/**
	 * Gramps Web gives out one token a second to everybody together.
	 */
	@Test
	void refusedTokenIsAskedForAgain() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		this.accounts.forgetAccessTokens();
		GRAMPS.refuseNextTokens(1);

		assertThat(this.accounts.accessToken(FakeGramps.USERNAME)).startsWith("access-token-");
	}

	@Test
	void agentHasToSignInAgainAfterPasswordChange() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		TestAgent claude = TestAgent.claude(this.mvc);
		String tokens = claude.connectAndGetTokens(this.person);
		this.accounts.forgetAccessTokens();
		GRAMPS.changePassword();

		assertThatExceptionOfType(SignedOutException.class)
			.isThrownBy(() -> this.accounts.accessToken(FakeGramps.USERNAME));

		listTools(accessToken(tokens)).andExpect(status().isUnauthorized());
		claude.refresh(tokens).andExpect(status().isBadRequest());
	}

	/**
	 * A password is changed when somebody else knows it, and their agents must not come back
	 * together with the owner.
	 */
	@Test
	void signInAfterPasswordChangeDoesNotBringOldAgentsBack() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		TestAgent claude = TestAgent.claude(this.mvc);
		String tokens = claude.connectAndGetTokens(this.person);
		GRAMPS.changePassword();

		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD).andExpect(status().is3xxRedirection());

		listTools(accessToken(tokens)).andExpect(status().isUnauthorized());
		claude.refresh(tokens).andExpect(status().isBadRequest());
		listTools(claude.connect(this.person)).andExpect(status().isOk());
	}

	@Test
	void anotherSignInKeepsAgentsConnected() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		String token = TestAgent.claude(this.mvc).connect(this.person);

		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);

		listTools(token).andExpect(status().isOk());
	}

	@Test
	void refreshedConnectionKeepsTheTokenInUse() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		TestAgent claude = TestAgent.claude(this.mvc);
		String tokens = claude.connectAndGetTokens(this.person);

		claude.refreshed(tokens);

		listTools(accessToken(tokens)).andExpect(status().isOk());
	}

	@Test
	void closedConnectionStopsWorkingAtOnce() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		String tokens = TestAgent.claude(this.mvc).connectAndGetTokens(this.person);
		String id = JsonPath.<String>read(tokens, "$.refresh_token").split("\\.")[0];

		this.authorizations.remove(this.authorizations.findById(id));

		listTools(accessToken(tokens)).andExpect(status().isUnauthorized());
	}

	private static String accessToken(String tokens) {
		return JsonPath.read(tokens, "$.access_token");
	}

}

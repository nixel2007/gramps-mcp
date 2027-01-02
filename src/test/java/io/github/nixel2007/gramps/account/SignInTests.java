package io.github.nixel2007.gramps.account;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import com.jayway.jsonpath.JsonPath;
import io.github.nixel2007.gramps.FakeGramps;
import io.github.nixel2007.gramps.FakeGrampsTest;
import io.github.nixel2007.gramps.agent.TestAgent;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.core.Ordered;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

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

	@Autowired
	private ConfigurableApplicationContext context;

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

		this.authorizations.remove(this.authorizations.findById(connection(tokens)));

		listTools(accessToken(tokens)).andExpect(status().isUnauthorized());
	}

	@Test
	void personCanSignInWhenGrampsHasNewKey() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		String token = TestAgent.claude(this.mvc).connect(this.person);
		GRAMPS.changeKey();

		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD).andExpect(redirectedUrl("/"));

		listTools(token).andExpect(status().isUnauthorized());
		listTools(TestAgent.claude(this.mvc).connect(this.person)).andExpect(status().isOk());
	}

	/**
	 * Otherwise an agent connects without a password and then cannot read anything.
	 */
	@Test
	void browserHasToSignInAgainAfterPasswordChange() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		endSession();
		String request = TestAgent.claude(this.mvc).authorizeUri().build().encode().toUriString();

		String sameRequest = TestAgent.redirect(open(request));
		assertThat(sameRequest).endsWith(request);
		assertThat(TestAgent.redirect(open(sameRequest))).endsWith("/login");

		assertThat(TestAgent.redirect(signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD)))
			.contains("/oauth2/authorize?");
		listTools(TestAgent.claude(this.mvc).connect(this.person)).andExpect(status().isOk());
	}

	/**
	 * The browser of somebody who knew the old password must not get the new session.
	 */
	@Test
	void signInAfterPasswordChangeDoesNotLetOtherBrowsersIn() throws Exception {
		RequestPostProcessor stranger = browser();
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD, stranger);
		TestAgent claude = TestAgent.claude(this.mvc);
		GRAMPS.changePassword();

		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);

		assertThat(TestAgent.redirect(claude.request(stranger))).doesNotContain("/connect?");
		assertThat(TestAgent.redirect(claude.request(stranger))).endsWith("/login");
		listTools(claude.connect(this.person)).andExpect(status().isOk());
	}

	@Test
	void answerAfterPasswordChangeLeadsToSignIn() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		TestAgent claude = TestAgent.claude(this.mvc);
		String confirmation = claude.askedToConfirm(this.person);
		endSession();

		assertThat(TestAgent.redirect(claude.answer(confirmation, this.person, "gramps"))).endsWith("/login");
	}

	/**
	 * The agent refreshes its token at the very moment when the connection is closed.
	 */
	@Test
	void closedConnectionIsNotBroughtBackByLateSave() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		String tokens = TestAgent.claude(this.mvc).connectAndGetTokens(this.person);
		OAuth2Authorization beingRefreshed = this.authorizations.findById(connection(tokens));
		endSession();

		this.authorizations.save(beingRefreshed);

		assertThat(this.authorizations.findById(connection(tokens))).isNull();
		listTools(accessToken(tokens)).andExpect(status().isUnauthorized());
	}

	/**
	 * The owner signs in from two browsers and connects an agent in one of them, while the
	 * other is still closing the connections of the old session.
	 */
	@Test
	void endOfOldSessionDoesNotCloseNewConnections() throws Exception {
		signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
		RequestPostProcessor owner = browser();
		AtomicReference<Future<String>> newConnection = new AtomicReference<>();
		try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
			WhenSessionEnds listener = new WhenSessionEnds(() -> {
				newConnection.set(executor.submit(() -> {
					signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD, owner);
					return TestAgent.claude(this.mvc).connect(owner);
				}));
				waitAMoment(newConnection.get());
			});
			this.context.addApplicationListener(listener);
			GRAMPS.changePassword();
			try {
				signIn(FakeGramps.USERNAME, FakeGramps.PASSWORD);
			}
			finally {
				this.context.removeApplicationListener(listener);
			}

			listTools(newConnection.get().get(10, TimeUnit.SECONDS)).andExpect(status().isOk());
		}
	}

	private static void waitAMoment(Future<String> future) {
		try {
			future.get(1, TimeUnit.SECONDS);
		}
		catch (TimeoutException ex) {
			// It goes on after the old session has ended
		}
		catch (InterruptedException | ExecutionException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private void endSession() {
		this.accounts.forgetAccessTokens();
		GRAMPS.changePassword();
		assertThatExceptionOfType(SignedOutException.class)
			.isThrownBy(() -> this.accounts.accessToken(FakeGramps.USERNAME));
	}

	private static String connection(String tokens) {
		return JsonPath.<String>read(tokens, "$.refresh_token").split("\\.")[0];
	}

	/**
	 * Runs once, before the server itself learns about the end of the session.
	 */
	private static final class WhenSessionEnds
			implements ApplicationListener<PayloadApplicationEvent<SessionEndedEvent>>, Ordered {

		private final AtomicBoolean done = new AtomicBoolean();

		private final Runnable action;

		private WhenSessionEnds(Runnable action) {
			this.action = action;
		}

		@Override
		public void onApplicationEvent(PayloadApplicationEvent<SessionEndedEvent> event) {
			if (this.done.compareAndSet(false, true)) {
				this.action.run();
			}
		}

		@Override
		public int getOrder() {
			return Ordered.HIGHEST_PRECEDENCE;
		}

	}

	private static String accessToken(String tokens) {
		return JsonPath.read(tokens, "$.access_token");
	}

}

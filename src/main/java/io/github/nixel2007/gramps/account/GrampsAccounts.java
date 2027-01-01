package io.github.nixel2007.gramps.account;

import java.time.Duration;
import java.util.function.Supplier;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.nixel2007.gramps.account.TokenApi.Credentials;
import io.github.nixel2007.gramps.account.TokenApi.Tokens;
import io.github.nixel2007.gramps.store.SecretStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Gramps Web accounts of the people who have signed in. The refresh token that Gramps Web
 * gives for a password has no end of life, so the password is needed only once.
 */
public class GrampsAccounts {

	private static final String REFRESH_TOKEN = "gramps-refresh-token:";

	/**
	 * Gramps Web gives out one token a second to everybody together.
	 */
	private static final Duration PAUSE = Duration.ofMillis(1100);

	private static final int ATTEMPTS = 4;

	private static final Logger log = LoggerFactory.getLogger(GrampsAccounts.class);

	/**
	 * Access tokens live for 15 minutes.
	 */
	private final Cache<String, String> accessTokens = Caffeine.newBuilder()
		.expireAfterWrite(Duration.ofMinutes(12))
		.build();

	private final TokenApi api;

	private final SecretStore secrets;

	private final ApplicationEventPublisher events;

	private final TransactionOperations transaction;

	GrampsAccounts(TokenApi api, SecretStore secrets, ApplicationEventPublisher events,
			TransactionOperations transaction) {
		this.api = api;
		this.secrets = secrets;
		this.events = events;
		this.transaction = transaction;
	}

	/**
	 * @return whether Gramps Web knows this name and password
	 */
	public boolean signIn(String username, String password) {
		Tokens tokens;
		try {
			tokens = oneAtATime(() -> this.api.signIn(new Credentials(username, password)));
		}
		catch (HttpClientErrorException.Forbidden | HttpClientErrorException.Unauthorized
				| HttpClientErrorException.UnprocessableContent ex) {
			return false;
		}
		endSessionIfRevoked(username);
		this.secrets.save(REFRESH_TOKEN + username, tokens.refreshToken());
		this.accessTokens.put(username, tokens.accessToken());
		return true;
	}

	/**
	 * Without this check agents that were connected before a change of the password would
	 * get the new session.
	 */
	private void endSessionIfRevoked(String username) {
		if (!isSignedIn(username)) {
			return;
		}
		try {
			refresh(username);
		}
		catch (SignedOutException ex) {
			// The session is over, and a new one begins
		}
	}

	/**
	 * @throws SignedOutException if the person has to sign in again
	 */
	public String accessToken(String username) {
		// Requests of one person wait for the same token instead of asking for several
		return this.accessTokens.get(username, this::refresh);
	}

	private String refresh(String username) {
		String refreshToken = this.secrets.find(REFRESH_TOKEN + username).orElseThrow(SignedOutException::new);
		try {
			return oneAtATime(() -> this.api.refresh("Bearer " + refreshToken)).accessToken();
		}
		catch (HttpClientErrorException.Forbidden | HttpClientErrorException.Unauthorized ex) {
			endSession(username, refreshToken);
			throw new SignedOutException();
		}
	}

	/**
	 * In one transaction: a new session of the same person begins only after everything from
	 * the old one is closed.
	 */
	private void endSession(String username, String refreshToken) {
		this.transaction.executeWithoutResult((status) -> {
			// Nothing is deleted if the person has signed in again in the meantime
			if (this.secrets.delete(REFRESH_TOKEN + username, refreshToken)) {
				log.info("Gramps Web has ended the session of an account");
				this.events.publishEvent(new SessionEndedEvent(username));
			}
		});
	}

	/**
	 * Gramps Web does not accept this access token although it should still be valid.
	 */
	void refused(String username, String accessToken) {
		this.accessTokens.asMap().remove(username, accessToken);
	}

	private synchronized Tokens oneAtATime(Supplier<Tokens> request) {
		for (int attempt = 1;; attempt++) {
			try {
				return request.get();
			}
			catch (HttpClientErrorException.TooManyRequests ex) {
				if (attempt == ATTEMPTS) {
					throw ex;
				}
				pause();
			}
		}
	}

	private static void pause() {
		try {
			Thread.sleep(PAUSE);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while waiting for Gramps Web", ex);
		}
	}

	public boolean isSignedIn(String username) {
		return username != null && this.secrets.find(REFRESH_TOKEN + username).isPresent();
	}

	void forgetAccessTokens() {
		this.accessTokens.invalidateAll();
	}

}

package io.github.nixel2007.gramps.account;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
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
import org.springframework.web.client.ResourceAccessException;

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

	/**
	 * Fair, so everybody gets a token in the order of asking.
	 */
	private final Lock tokenQueue = new ReentrantLock(true);

	/**
	 * Anybody can try to sign in, any number of times. Only one of them at a time gets into
	 * the common queue, so those who read the tree never wait for more than one.
	 */
	private final Lock signInQueue = new ReentrantLock(true);

	private final TokenApi api;

	private final SecretStore secrets;

	private final ApplicationEventPublisher events;

	private final TransactionOperations transaction;

	private final Duration patience;

	/**
	 * @param patience how long a request may wait for its turn
	 */
	GrampsAccounts(TokenApi api, SecretStore secrets, ApplicationEventPublisher events,
			TransactionOperations transaction, Duration patience) {
		this.api = api;
		this.secrets = secrets;
		this.events = events;
		this.transaction = transaction;
		this.patience = patience;
	}

	/**
	 * @return whether Gramps Web knows this name and password
	 */
	public boolean signIn(String username, String password) {
		Tokens tokens;
		try {
			tokens = inTurn(this.signInQueue,
					() -> oneAtATime(() -> this.api.signIn(new Credentials(username, password))));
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
		catch (HttpClientErrorException.Forbidden | HttpClientErrorException.Unauthorized
				| HttpClientErrorException.UnprocessableContent ex) {
			// The last one means that Gramps Web has a new key and did not sign this token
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

	private Tokens oneAtATime(Supplier<Tokens> request) {
		return inTurn(this.tokenQueue, () -> repeated(request));
	}

	private <T> T inTurn(Lock queue, Supplier<T> request) {
		try {
			if (!queue.tryLock(this.patience.toMillis(), TimeUnit.MILLISECONDS)) {
				throw new ResourceAccessException("Too many requests are waiting for Gramps Web. Try again later.");
			}
		}
		catch (InterruptedException ex) {
			throw interrupted(ex);
		}
		try {
			return request.get();
		}
		finally {
			queue.unlock();
		}
	}

	private static Tokens repeated(Supplier<Tokens> request) {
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
			throw interrupted(ex);
		}
	}

	private static IllegalStateException interrupted(InterruptedException ex) {
		Thread.currentThread().interrupt();
		return new IllegalStateException("Interrupted while waiting for Gramps Web", ex);
	}

	public boolean isSignedIn(String username) {
		return username != null && this.secrets.find(REFRESH_TOKEN + username).isPresent();
	}

	void forgetAccessTokens() {
		this.accessTokens.invalidateAll();
	}

}

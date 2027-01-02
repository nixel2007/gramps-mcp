package io.github.nixel2007.gramps.account;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import io.github.nixel2007.gramps.store.SecretStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * Everybody waits for tokens in one queue, and strangers can sign in as often as they
 * like. They must not hold up those who read the tree.
 */
class TokenQueueTests {

	private final SlowGramps gramps = new SlowGramps();

	private final ExecutorService executor = Executors.newCachedThreadPool();

	@AfterEach
	void letEverybodyGo() {
		this.gramps.answers.release(100);
		this.executor.shutdown();
	}

	@Test
	void signInsDoNotHoldUpReading() throws Exception {
		GrampsAccounts accounts = accounts(Duration.ofSeconds(20));
		for (int i = 0; i < 5; i++) {
			this.executor.submit(() -> accounts.signIn("stranger", "guess"));
			pause();
		}
		Future<String> reading = this.executor.submit(() -> accounts.accessToken("owner"));
		pause();

		this.gramps.answers.release(100);

		assertThat(reading.get(10, TimeUnit.SECONDS)).isEqualTo("access-token");
		assertThat(this.gramps.requests.indexOf("refresh")).isEqualTo(1);
	}

	@Test
	void waitingEnds() throws Exception {
		GrampsAccounts accounts = accounts(Duration.ofMillis(200));
		this.executor.submit(() -> accounts.signIn("stranger", "guess"));
		pause();

		Future<String> reading = this.executor.submit(() -> accounts.accessToken("owner"));
		Future<Boolean> signIn = this.executor.submit(() -> accounts.signIn("owner", "password"));

		assertTooBusy(reading);
		assertTooBusy(signIn);
		assertThat(this.gramps.requests).containsExactly("signIn");
	}

	private static void assertTooBusy(Future<?> request) {
		assertThatExceptionOfType(ExecutionException.class).isThrownBy(() -> request.get(5, TimeUnit.SECONDS))
			.withCauseInstanceOf(ResourceAccessException.class);
	}

	private GrampsAccounts accounts(Duration patience) {
		Secrets secrets = new Secrets();
		secrets.save("gramps-refresh-token:owner", "refresh-token");
		return new GrampsAccounts(this.gramps, secrets, (event) -> {
		}, TransactionOperations.withoutTransaction(), patience);
	}

	/**
	 * Long enough for a request to take its place in the queue.
	 */
	private static void pause() throws InterruptedException {
		Thread.sleep(100);
	}

	private static final class SlowGramps implements TokenApi {

		private final List<String> requests = new CopyOnWriteArrayList<>();

		private final Semaphore answers = new Semaphore(0);

		@Override
		public Tokens signIn(Credentials credentials) {
			return answer("signIn");
		}

		@Override
		public Tokens refresh(String refreshToken) {
			return answer("refresh");
		}

		private Tokens answer(String request) {
			this.requests.add(request);
			this.answers.acquireUninterruptibly();
			return new Tokens("access-token", "refresh-token");
		}

	}

	private static final class Secrets implements SecretStore {

		private final Map<String, String> content = new ConcurrentHashMap<>();

		@Override
		public Optional<String> find(String name) {
			return Optional.ofNullable(this.content.get(name));
		}

		@Override
		public void save(String name, String value) {
			this.content.put(name, value);
		}

		@Override
		public boolean delete(String name, String value) {
			return this.content.remove(name, value);
		}

	}

}

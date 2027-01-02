package io.github.nixel2007.gramps.account;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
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

	/**
	 * The last one is for a request that has already given up.
	 */
	private static final Set<Thread.State> WAITING = Set.of(Thread.State.WAITING, Thread.State.TIMED_WAITING,
			Thread.State.TERMINATED);

	private final SlowGramps gramps= new SlowGramps();

	@AfterEach
	void letEverybodyGo() {
		this.gramps.answers.release(100);
	}

	@Test
	void signInsDoNotHoldUpReading() throws Exception {
		GrampsAccounts accounts = accounts(Duration.ofSeconds(20));
		for (int i = 0; i < 5; i++) {
			waiting(() -> accounts.signIn("stranger", "guess"));
		}
		Future<String> reading = waiting(() -> accounts.accessToken("owner"));

		this.gramps.answers.release(100);

		assertThat(reading.get(10, TimeUnit.SECONDS)).isEqualTo("access-token");
		assertThat(this.gramps.requests.indexOf("refresh")).isEqualTo(1);
	}

	@Test
	void waitingEnds() throws Exception {
		GrampsAccounts accounts = accounts(Duration.ofMillis(200));
		waiting(() -> accounts.signIn("stranger", "guess"));

		Future<String> reading = waiting(() -> accounts.accessToken("owner"));
		Future<Boolean> signIn = waiting(() -> accounts.signIn("owner", "password"));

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
	 * Starts a request and returns when it waits for its turn or for the answer.
	 */
	private static <T> Future<T> waiting(Callable<T> request) throws InterruptedException {
		FutureTask<T> task = new FutureTask<>(request);
		Thread thread = Thread.ofPlatform().daemon().start(task);
		Instant deadline = Instant.now().plusSeconds(10);
		while (!WAITING.contains(thread.getState())) {
			assertThat(Instant.now()).as("The request does not wait").isBefore(deadline);
			Thread.sleep(5);
		}
		return task;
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

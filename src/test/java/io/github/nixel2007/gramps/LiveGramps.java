package io.github.nixel2007.gramps;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Map;

import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.RestClient;

/**
 * A real Gramps Web with the example tree. It starts when the first test needs it, and all
 * the tests share it.
 */
final class LiveGramps {

	private static final String IMAGE = "ghcr.io/gramps-project/grampsweb:26.12.2";

	private static final int PORT = 5000;

	private static final String EXAMPLE = "/venv/share/doc/gramps/example/gramps/example.gramps";

	/**
	 * Testcontainers removes it when the tests end.
	 */
	private static final GenericContainer<?> CONTAINER = started();

	private LiveGramps() {
	}

	static String url() {
		return "http://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(PORT);
	}

	/**
	 * @return asks Gramps Web itself with the rights of the account that the tests use
	 */
	static RestClient client() {
		return client(url());
	}

	private static RestClient client(String url) {
		RestClient client = RestClient.create(url + "/api");
		Map<String, String> tokens = client.post()
			.uri("/token/")
			.body(Map.of("username", FakeGramps.USERNAME, "password", FakeGramps.PASSWORD))
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return client.mutate().defaultHeaders((headers) -> headers.setBearerAuth(tokens.get("access_token"))).build();
	}

	private static GenericContainer<?> started() {
		GenericContainer<?> container = new GenericContainer<>(IMAGE).withExposedPorts(PORT)
			.withEnv(Map.of("GRAMPSWEB_TREE", "Test", "GRAMPSWEB_RATELIMIT_ENABLED", "false", "GRAMPSWEB_SECRET_KEY",
					"only-for-local-tests-0123456789abcdef"))
			.waitingFor(Wait.forHttp("/api/metadata/").forStatusCode(401).withStartupTimeout(Duration.ofMinutes(3)));
		container.start();
		try {
			addOwner(container);
			importExample(container);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Gramps Web has started, but cannot be prepared", ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while preparing Gramps Web", ex);
		}
		return container;
	}

	private static void addOwner(GenericContainer<?> container) throws IOException, InterruptedException {
		ExecResult added = container.execInContainer("python3", "-m", "gramps_webapi", "--config",
				"/app/config/config.cfg", "user", "add", FakeGramps.USERNAME, FakeGramps.PASSWORD, "--role", "4");
		if (added.getExitCode() != 0) {
			throw new IllegalStateException("The account is not added: " + added.getStderr());
		}
	}

	private static void importExample(GenericContainer<?> container) {
		byte[] example = container.copyFileFromContainer(EXAMPLE, InputStream::readAllBytes);
		client("http://" + container.getHost() + ":" + container.getMappedPort(PORT)).post()
			.uri("/importers/gramps/file")
			.body(example)
			.retrieve()
			.toBodilessEntity();
	}

}

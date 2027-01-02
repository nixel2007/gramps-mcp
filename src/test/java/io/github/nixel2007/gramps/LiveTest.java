package io.github.nixel2007.gramps;

import org.testcontainers.junit.jupiter.Testcontainers;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

/**
 * The server works with a real Gramps Web. Without Docker such tests are skipped.
 */
@Testcontainers(disabledWithoutDocker = true)
public abstract class LiveTest extends ServerTest {

	@DynamicPropertySource
	static void liveGramps(DynamicPropertyRegistry registry) {
		registry.add("app.gramps-url", LiveGramps::url);
	}

	/**
	 * @return Gramps Web itself, for what the tools do not do or do not show
	 */
	protected static RestClient gramps() {
		return LiveGramps.client();
	}

}

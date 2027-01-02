package io.github.nixel2007.gramps;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.testcontainers.DockerClientFactory;

import static org.assertj.core.api.Assertions.assertThat;

class DockerTests {

	/**
	 * Otherwise nobody would notice that the tests with a real Gramps Web are skipped.
	 */
	@Test
	@EnabledIfEnvironmentVariable(named = "CI", matches = "true")
	void liveTestsAreNotSkippedInCi() {
		assertThat(DockerClientFactory.instance().isDockerAvailable()).isTrue();
	}

}

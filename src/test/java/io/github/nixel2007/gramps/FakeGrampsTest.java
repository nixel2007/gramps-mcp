package io.github.nixel2007.gramps;

import org.junit.jupiter.api.BeforeEach;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The server with a fake Gramps Web behind it.
 */
public abstract class FakeGrampsTest extends ServerTest {

	protected static final FakeGramps GRAMPS = new FakeGramps();

	@DynamicPropertySource
	static void fakeGramps(DynamicPropertyRegistry registry) {
		registry.add("app.gramps-url", GRAMPS::url);
	}

	@BeforeEach
	void emptyGramps() {
		GRAMPS.reset();
	}

}

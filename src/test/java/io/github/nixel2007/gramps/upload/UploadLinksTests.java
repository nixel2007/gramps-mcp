package io.github.nixel2007.gramps.upload;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import io.github.nixel2007.gramps.account.SessionEndedEvent;
import io.github.nixel2007.gramps.upload.UploadLinks.UnknownUploadLinkException;
import org.junit.jupiter.api.Test;

import org.springframework.security.authentication.TestingAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class UploadLinksTests {

	private Instant now = Instant.parse("2027-01-02T08:00:00Z");

	private final UploadLinks links = new UploadLinks(() -> this.now);

	@Test
	void linkWorksAgainAfterFailedUpload() {
		String key = link();

		failedUpload(key, () -> {
		});

		assertThat(this.links.<String>use(key, UploadLinks.Pending::description)).isEqualTo("Scan");
		assertRefused(key);
	}

	@Test
	void linkExpires() {
		String key = link();

		this.now = this.now.plus(UploadLinks.LIFETIME).plus(Duration.ofSeconds(1));

		assertRefused(key);
	}

	@Test
	void endOfSessionCancelsLinks() {
		String key = link();

		this.links.dropAll(new SessionEndedEvent("lewis"));

		assertRefused(key);
	}

	@Test
	void endOfSessionCancelsLinkThatIsInUse() {
		String key = link();

		failedUpload(key, () -> this.links.dropAll(new SessionEndedEvent("lewis")));

		assertRefused(key);
	}

	private String link() {
		return this.links.create(new TestingAuthenticationToken("lewis", null), "Scan", null, List.of());
	}

	private void failedUpload(String key, Runnable meanwhile) {
		assertThatIllegalStateException().isThrownBy(() -> this.links.use(key, (link) -> {
			meanwhile.run();
			throw new IllegalStateException("Gramps Web does not answer");
		}));
	}

	private void assertRefused(String key) {
		assertThatExceptionOfType(UnknownUploadLinkException.class)
			.isThrownBy(() -> this.links.use(key, (link) -> "used"));
	}

}

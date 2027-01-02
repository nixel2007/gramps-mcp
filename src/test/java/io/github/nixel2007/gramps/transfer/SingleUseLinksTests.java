package io.github.nixel2007.gramps.transfer;

import java.time.Duration;
import java.time.Instant;

import io.github.nixel2007.gramps.account.SessionEndedEvent;
import io.github.nixel2007.gramps.transfer.SingleUseLinks.UnknownLinkException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class SingleUseLinksTests {

	private Instant now = Instant.parse("2027-01-02T08:00:00Z");

	private final SingleUseLinks<String> links = new SingleUseLinks<>(() -> this.now);

	@AfterEach
	void signOut() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void linkWorksAgainAfterFailedTransfer() {
		String key = link();

		failedTransfer(key, () -> {
		});

		assertThat(this.links.<String>use(key, (purpose) -> purpose)).isEqualTo("Scan");
		assertRefused(key);
	}

	@Test
	void linkWorksForItsOwner() {
		String key = link();
		SecurityContextHolder.clearContext();

		String user = this.links.use(key,
				(purpose) -> SecurityContextHolder.getContext().getAuthentication().getName());

		assertThat(user).isEqualTo("lewis");
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
	}

	@Test
	void linkExpires() {
		String key = link();

		this.now = this.now.plus(SingleUseLinks.LIFETIME).plus(Duration.ofSeconds(1));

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

		failedTransfer(key, () -> this.links.dropAll(new SessionEndedEvent("lewis")));

		assertRefused(key);
	}

	private String link() {
		SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("lewis", null));
		return this.links.create("Scan");
	}

	private void failedTransfer(String key, Runnable meanwhile) {
		assertThatIllegalStateException().isThrownBy(() -> this.links.use(key, (purpose) -> {
			meanwhile.run();
			throw new IllegalStateException("Gramps Web does not answer");
		}));
	}

	private void assertRefused(String key) {
		assertThatExceptionOfType(UnknownLinkException.class)
			.isThrownBy(() -> this.links.use(key, (purpose) -> "used"));
	}

}

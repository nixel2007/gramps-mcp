package io.github.nixel2007.gramps.upload;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import io.github.nixel2007.gramps.account.SessionEndedEvent;
import io.github.nixel2007.gramps.api.Draft;
import io.github.nixel2007.gramps.view.TreeReader.Known;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Keys that let one file through without signing in. They live in memory only, so a
 * restart cancels them.
 */
@Component
public class UploadLinks {

	public static final Duration LIFETIME = Duration.ofMinutes(15);

	private final Map<String, Pending> pending = new ConcurrentHashMap<>();

	private final Set<String> inUse = ConcurrentHashMap.newKeySet();

	private final SecureRandom random= new SecureRandom();

	private final InstantSource clock;

	@Autowired
	UploadLinks() {
		this(InstantSource.system());
	}

	UploadLinks(InstantSource clock) {
		this.clock = clock;
	}

	/**
	 * @param owner whose tree the file goes to
	 * @param owners records to attach the file to
	 */
	public record Pending(Authentication owner, String description, Draft.Date date, List<Known> owners,
			Instant expiresAt) {
	}

	/**
	 * @return the key
	 */
	public String create(Authentication owner, String description, Draft.Date date, List<Known> owners) {
		dropExpired();
		byte[] key = new byte[32];
		this.random.nextBytes(key);
		String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(key);
		this.pending.put(encoded,
				new Pending(owner, description, date, owners, this.clock.instant().plus(LIFETIME)));
		return encoded;
	}

	/**
	 * The key is spent only if the upload succeeds, and never serves two uploads at once.
	 */
	<T> T use(String key, Function<Pending, T> upload) {
		dropExpired();
		if (!this.inUse.add(key)) {
			throw new UnknownUploadLinkException();
		}
		try {
			Pending found = this.pending.get(key);
			if (found == null) {
				throw new UnknownUploadLinkException();
			}
			T result = upload.apply(found);
			this.pending.remove(key);
			return result;
		}
		finally {
			this.inUse.remove(key);
		}
	}

	private void dropExpired() {
		Instant now = this.clock.instant();
		this.pending.values().removeIf((link) -> now.isAfter(link.expiresAt()));
	}

	@EventListener
	void dropAll(SessionEndedEvent event) {
		this.pending.values().removeIf((link) -> link.owner().getName().equals(event.username()));
	}

	static class UnknownUploadLinkException extends RuntimeException {

		UnknownUploadLinkException() {
			super("This link was already used or has expired. Ask for a new one with create_upload_link.");
		}

	}

}

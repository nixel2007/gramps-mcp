package io.github.nixel2007.gramps.transfer;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import io.github.nixel2007.gramps.account.SessionEndedEvent;

import org.springframework.context.event.EventListener;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;

/**
 * Keys that let one file through without signing in. They live in memory only, so a
 * restart cancels them.
 *
 * @param <T> what the link is for
 */
public class SingleUseLinks<T> {

	public static final Duration LIFETIME = Duration.ofMinutes(15);

	private final Map<String, Pending<T>> pending = new ConcurrentHashMap<>();

	private final Set<String> inUse = ConcurrentHashMap.newKeySet();

	private final SecureRandom random = new SecureRandom();

	private final InstantSource clock;

	SingleUseLinks() {
		this(InstantSource.system());
	}

	SingleUseLinks(InstantSource clock) {
		this.clock = clock;
	}

	private record Pending<T>(Authentication owner, T purpose, Instant expiresAt) {
	}

	/**
	 * The link works with the rights of the person who is signed in now.
	 * @return the key
	 */
	public String create(T purpose) {
		dropExpired();
		byte[] bytes = new byte[32];
		this.random.nextBytes(bytes);
		String key = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		this.pending.put(key, new Pending<>(SecurityContextHolder.getContext().getAuthentication(), purpose,
				this.clock.instant().plus(LIFETIME)));
		return key;
	}

	/**
	 * The key is spent only if the transfer succeeds, and never serves two at once.
	 * @param transfer runs on behalf of the person who has created the link
	 */
	<R> R use(String key, Function<T, R> transfer) {
		dropExpired();
		if (!this.inUse.add(key)) {
			throw new UnknownLinkException();
		}
		try {
			Pending<T> found = this.pending.get(key);
			if (found == null) {
				throw new UnknownLinkException();
			}
			// The request itself is anonymous
			SecurityContextHolder.setContext(new SecurityContextImpl(found.owner()));
			R result = transfer.apply(found.purpose());
			this.pending.remove(key);
			return result;
		}
		finally {
			SecurityContextHolder.clearContext();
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

	static class UnknownLinkException extends RuntimeException {

		UnknownLinkException() {
			super("This link was already used or has expired. Ask for a new one.");
		}

	}

}

package io.github.nixel2007.gramps.config;

import java.io.IOException;

import io.github.nixel2007.gramps.account.SessionEndedEvent;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.context.event.EventListener;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.SessionManagementConfigurer;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.session.SessionInformationExpiredEvent;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Browsers in which people have signed in. When Gramps Web ends a session, all browsers of
 * this person have to sign in again. Otherwise one that knew only the old password could
 * still connect an agent.
 */
class BrowserSessions {

	private static final int ANY_NUMBER = -1;

	private final SessionRegistry registry;

	BrowserSessions(SessionRegistry registry) {
		this.registry = registry;
	}

	void watch(SessionManagementConfigurer<HttpSecurity> sessions) {
		sessions.sessionConcurrency((concurrency) -> concurrency.maximumSessions(ANY_NUMBER)
			.sessionRegistry(this.registry)
			.expiredSessionStrategy(BrowserSessions::startAgain));
	}

	@EventListener
	void endAll(SessionEndedEvent event) {
		this.registry.getAllSessions(event.username(), false).forEach(SessionInformation::expireNow);
	}

	/**
	 * The old session is gone by now, so the same page asks to sign in and opens after that.
	 */
	private static void startAgain(SessionInformationExpiredEvent event) throws IOException {
		HttpServletRequest request = event.getRequest();
		boolean canRepeat = HttpMethod.GET.matches(request.getMethod());
		event.getResponse()
			.sendRedirect(canRepeat ? ServletUriComponentsBuilder.fromRequest(request).build().toUriString()
					: PagesConfiguration.LOGIN);
	}

}

package io.github.nixel2007.gramps.agent;

import io.github.nixel2007.gramps.account.GrampsAccounts;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.client.metadata.ClientIdMetadataDocumentResolver;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;

@Configuration(proxyBeanMethods = false)
class AgentConfiguration {

	@Bean
	ClientIdMetadataDocumentResolver agentDocuments() {
		return new AgentDocuments();
	}

	@Bean
	RegisteredClientRepository agents(ClientIdMetadataDocumentResolver documents) {
		return new Agents(documents);
	}

	@Bean
	OAuth2AuthorizationConsentService noRememberedConsents() {
		return new NoRememberedConsents();
	}

	/**
	 * When Gramps Web has ended the session of a person, their agent cannot refresh a token
	 * either, so it asks to sign in again instead of failing on every call.
	 */
	@Bean
	OAuth2TokenCustomizer<JwtEncodingContext> tokensOnlyForSignedIn(GrampsAccounts accounts) {
		return (context) -> {
			if (!accounts.isSignedIn(context.getPrincipal().getName())) {
				throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT);
			}
		};
	}

}

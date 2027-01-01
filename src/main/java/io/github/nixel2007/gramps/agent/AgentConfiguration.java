package io.github.nixel2007.gramps.agent;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.client.metadata.ClientIdMetadataDocumentResolver;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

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

	@Bean
	AgentConnections agentConnections(OAuth2AuthorizationService authorizations, JdbcOperations jdbc) {
		return new AgentConnections(authorizations, jdbc);
	}

}

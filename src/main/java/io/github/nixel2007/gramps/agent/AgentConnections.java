package io.github.nixel2007.gramps.agent;

import io.github.nixel2007.gramps.account.SessionEndedEvent;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;

/**
 * Connections between people and their agents. An access token names its connection and
 * works only as long as the connection exists, no matter how long the token itself lives.
 */
public class AgentConnections implements OAuth2TokenCustomizer<JwtEncodingContext> {

	private static final String CONNECTION = "connection";

	private final OAuth2AuthorizationService authorizations;

	private final JdbcOperations jdbc;

	AgentConnections(OAuth2AuthorizationService authorizations, JdbcOperations jdbc) {
		this.authorizations = authorizations;
		this.jdbc = jdbc;
	}

	@Override
	public void customize(JwtEncodingContext context) {
		OAuth2Authorization connection = context.getAuthorization();
		if (connection != null) {
			context.getClaims().claim(CONNECTION, connection.getId());
		}
	}

	/**
	 * The refusal makes the agent offer to connect again.
	 */
	public JwtDecoder onlyConnected(JwtDecoder decoder) {
		return (token) -> {
			Jwt jwt = decoder.decode(token);
			String connection = jwt.getClaimAsString(CONNECTION);
			if (connection == null || this.authorizations.findById(connection) == null) {
				throw new BadJwtException("This agent is no longer connected");
			}
			return jwt;
		};
	}

	@EventListener
	void closeAll(SessionEndedEvent event) {
		this.jdbc.update("DELETE FROM oauth2_authorization WHERE principal_name = ?", event.username());
	}

}

package io.github.nixel2007.gramps.store;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.transaction.support.TransactionOperations;

/**
 * A closed connection stays closed. Spring reads an authorization, issues tokens and saves
 * it, and would add it again if it was deleted in between.
 */
class AgentAuthorizations extends JdbcOAuth2AuthorizationService {

	private static final Logger log = LoggerFactory.getLogger(AgentAuthorizations.class);

	private final TransactionOperations transaction;

	AgentAuthorizations(JdbcOperations jdbc, RegisteredClientRepository agents, TransactionOperations transaction) {
		super(jdbc, agents);
		this.transaction = transaction;
	}

	@Override
	public void save(OAuth2Authorization authorization) {
		this.transaction.executeWithoutResult((status) -> {
			if (isNew(authorization) || lock(authorization.getId())) {
				super.save(authorization);
			}
			else {
				// The tokens that the agent gets now do not work, and it offers to connect again
				log.info("The connection of {} was closed in the meantime", authorization.getRegisteredClientId());
			}
		});
	}

	/**
	 * It is saved for the first time when the person is asked about the agent, before there
	 * is anything to give out.
	 */
	private static boolean isNew(OAuth2Authorization authorization) {
		return authorization.getToken(OAuth2AuthorizationCode.class) == null && authorization.getAccessToken() == null
				&& authorization.getRefreshToken() == null;
	}

	/**
	 * Nobody can delete the authorization until the end of the transaction.
	 * @return whether it still exists
	 */
	private boolean lock(String id) {
		return !getJdbcOperations()
			.queryForList("SELECT id FROM oauth2_authorization WHERE id = ? FOR UPDATE", String.class, id)
			.isEmpty();
	}

}

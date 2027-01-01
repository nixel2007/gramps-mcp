package io.github.nixel2007.gramps.account;

import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.web.client.RestClientException;

/**
 * It is Gramps Web that checks the password. The password is not kept here.
 */
public class GrampsSignIn implements AuthenticationProvider {

	private final GrampsAccounts accounts;

	public GrampsSignIn(GrampsAccounts accounts) {
		this.accounts = accounts;
	}

	@Override
	public Authentication authenticate(Authentication attempt) {
		String username = attempt.getName();
		try {
			if (!this.accounts.signIn(username, String.valueOf(attempt.getCredentials()))) {
				throw new BadCredentialsException("Gramps Web does not know this name and password");
			}
		}
		catch (RestClientException ex) {
			throw new AuthenticationServiceException("Gramps Web does not answer", ex);
		}
		return UsernamePasswordAuthenticationToken.authenticated(username, null, AuthorityUtils.NO_AUTHORITIES);
	}

	@Override
	public boolean supports(Class<?> authentication) {
		return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
	}

}

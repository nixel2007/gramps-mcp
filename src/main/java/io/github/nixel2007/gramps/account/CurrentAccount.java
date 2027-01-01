package io.github.nixel2007.gramps.account;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.Assert;

/**
 * The Gramps Web account on whose behalf the current request is made.
 */
public class CurrentAccount {

	private final GrampsAccounts accounts;

	CurrentAccount(GrampsAccounts accounts) {
		this.accounts = accounts;
	}

	/**
	 * @return the value of the Authorization header for Gramps Web
	 */
	public String authorization() {
		Authentication current = SecurityContextHolder.getContext().getAuthentication();
		Assert.state(current != null, "There is no signed-in person in this request");
		return "Bearer " + this.accounts.accessToken(current.getName());
	}

}

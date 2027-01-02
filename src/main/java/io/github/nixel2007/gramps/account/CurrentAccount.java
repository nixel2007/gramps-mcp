package io.github.nixel2007.gramps.account;

import java.util.function.Function;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.Assert;
import org.springframework.web.client.HttpClientErrorException;

/**
 * The Gramps Web account on whose behalf the current request is made.
 */
public class CurrentAccount {

	private final GrampsAccounts accounts;

	CurrentAccount(GrampsAccounts accounts) {
		this.accounts = accounts;
	}

	/**
	 * @param request gets the value of the Authorization header. If Gramps Web refuses it,
	 * the request is made once more with a new one: nothing was done the first time
	 */
	public <T> T ask(Function<String, T> request) {
		Authentication current = SecurityContextHolder.getContext().getAuthentication();
		Assert.state(current != null, "There is no signed-in person in this request");
		String token = this.accounts.accessToken(current.getName());
		try {
			return request.apply("Bearer " + token);
		}
		catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.UnprocessableContent ex) {
			// The second one means a token signed with an old key, but also a wrong argument
			this.accounts.refused(current.getName(), token);
			return request.apply("Bearer " + this.accounts.accessToken(current.getName()));
		}
	}

}

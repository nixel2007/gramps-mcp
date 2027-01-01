package io.github.nixel2007.gramps.account;

/**
 * Gramps Web no longer accepts what the server has kept since the sign-in.
 */
public class SignedOutException extends RuntimeException {

	public SignedOutException() {
		super("Gramps Web has ended the session of this account, for example because its password was changed. "
				+ "Connect this server again to sign in.");
	}

}

package io.github.nixel2007.gramps.account;

import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

@HttpExchange("/api/token")
interface TokenApi {

	@PostExchange("/")
	Tokens signIn(@RequestBody Credentials credentials);

	/**
	 * @param refreshToken with the Bearer prefix
	 */
	@PostExchange("/refresh/")
	Tokens refresh(@RequestHeader(HttpHeaders.AUTHORIZATION) String refreshToken);

	record Credentials(String username, String password) {

		@Override
		public String toString() {
			return "Credentials[username=" + this.username + "]";
		}

	}

	/**
	 * @param refreshToken comes only after a sign-in and has no end of life
	 */
	record Tokens(String accessToken, String refreshToken) {

		@Override
		public String toString() {
			return "Tokens[]";
		}

	}

}

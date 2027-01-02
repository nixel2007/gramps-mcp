package io.github.nixel2007.gramps.config;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

/**
 * Server settings. They come from environment variables; without them the server does not
 * start.
 *
 * @param publicUrl the address of this server as agents and browsers see it
 * @param grampsUrl the address of Gramps Web whose accounts sign in here
 * @param secret encrypts the database
 */
@ConfigurationProperties("app")
public record AppProperties(String publicUrl, String grampsUrl, String secret, String dataDir) {

	private static final int MIN_SECRET_LENGTH = 24;

	public AppProperties {
		Assert.hasText(dataDir, "APP_DATA_DIR is not set");
		Assert.hasText(publicUrl, "APP_PUBLIC_URL is not set");
		Assert.hasText(grampsUrl, "APP_GRAMPS_URL is not set");
		Assert.isTrue(secret != null && secret.length() >= MIN_SECRET_LENGTH,
				"APP_SECRET must be at least " + MIN_SECRET_LENGTH + " characters long");
		publicUrl = withoutSlash(publicUrl);
		grampsUrl = withoutSlash(grampsUrl);
	}

	private static String withoutSlash(String url) {
		return StringUtils.trimTrailingCharacter(url.strip(), '/');
	}

	/**
	 * A separate key for each purpose, derived from the secret.
	 */
	public String deriveKey(String purpose) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(this.secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			byte[] key = mac.doFinal(purpose.getBytes(StandardCharsets.UTF_8));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(key);
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Override
	public String toString() {
		return "AppProperties[publicUrl=" + this.publicUrl + ", grampsUrl=" + this.grampsUrl + "]";
	}

}

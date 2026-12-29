package vn.edu.uit.nearby.nearby_backend.shared.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Stops the start when a signing secret is still a sample from the repository. Anyone can
 * read those, so with a sample {@code JWT_SECRET} anyone could sign a token for any user.
 * Only local development and tests allow them; the production image does not.
 */
@Component
class SampleSecretGuard {

	/**
	 * Every sample secret in {@code application.yml} and the {@code .env.example} files
	 * contains this text.
	 */
	private static final String SAMPLE_MARKER = "change-me";

	SampleSecretGuard(@Value("${app.security.sample-secrets-allowed}") boolean allowed, JwtProperties jwt,
			@Value("${app.identity.otp.hash-secret}") String otpHashSecret) {
		if (!allowed) {
			requireOwnSecret("JWT_SECRET", jwt.secret());
			requireOwnSecret("OTP_HASH_SECRET", otpHashSecret);
		}
	}

	private static void requireOwnSecret(String variable, String secret) {
		if (secret.contains(SAMPLE_MARKER)) {
			throw new IllegalStateException(variable + " is still the sample value from the repository; "
					+ "generate one with: openssl rand -base64 48");
		}
	}

}

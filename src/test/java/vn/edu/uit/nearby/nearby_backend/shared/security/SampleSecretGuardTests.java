package vn.edu.uit.nearby.nearby_backend.shared.security;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class SampleSecretGuardTests {

	private static final String OWN = "q7Jd0vYxq2mV3n8sR5tW1zB4cF6gH9kL";

	@ParameterizedTest
	@ValueSource(strings = { "change-me-to-a-random-string-of-at-least-32-bytes",
			"local-dev-secret-change-me-please-32b+", "local-dev-otp-secret-change-me-please-32b+" })
	void productionRefusesTheSampleSecretsWithoutPrintingThem(String sample) {
		assertThatIllegalStateException().isThrownBy(() -> guard(false, sample, OWN))
			.withMessageStartingWith("JWT_SECRET is still the sample value")
			.withMessageNotContaining(sample);
		assertThatIllegalStateException().isThrownBy(() -> guard(false, OWN, sample))
			.withMessageStartingWith("OTP_HASH_SECRET is still the sample value");
	}

	@Test
	void productionStartsWithItsOwnSecrets() {
		assertThatCode(() -> guard(false, OWN, OWN)).doesNotThrowAnyException();
	}

	@Test
	void localDevelopmentMayUseTheSamples() {
		assertThatCode(() -> guard(true, "local-dev-secret-change-me-please-32b+",
				"local-dev-otp-secret-change-me-please-32b+"))
			.doesNotThrowAnyException();
	}

	private static SampleSecretGuard guard(boolean allowed, String jwtSecret, String otpSecret) {
		return new SampleSecretGuard(allowed,
				new JwtProperties(jwtSecret, "nearby-backend", Duration.ofMinutes(15), Duration.ofDays(30)), otpSecret);
	}

}

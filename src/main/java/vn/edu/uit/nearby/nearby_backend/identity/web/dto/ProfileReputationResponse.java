package vn.edu.uit.nearby.nearby_backend.identity.web.dto;

import java.math.BigDecimal;

import org.jspecify.annotations.Nullable;

import io.swagger.v3.oas.annotations.media.Schema;
import vn.edu.uit.nearby.nearby_backend.identity.ReputationSummary;

/**
 * The reputation block of a profile (FR-ID-12 trust panel A31, FR-ID-13 public profile
 * A11; register ID-W2).
 */
@Schema(description = "Reputation shown on a profile; 50.0 / NEW for a new user (FR-RP-01)")
public record ProfileReputationResponse(
		@Schema(description = "R, 0-100, one decimal", example = "62.5") BigDecimal score,
		@Schema(description = "NEW | CAUTION | STANDARD | TRUSTED | HIGHLY_TRUSTED (FR-RP-08)") String tier,
		@Schema(description = "Published reviews about the user") long reviewCount,
		@Schema(description = "Completed transactions as buyer or seller") long completedCount,
		@Schema(description = "Always null in R1; the app shows \"—\" (FR-RP-10, R2)") @Nullable BigDecimal responseRate) {

	public static ProfileReputationResponse from(ReputationSummary summary) {
		return new ProfileReputationResponse(summary.score(), summary.tier(), summary.reviewCount(),
				summary.completedCount(), null);
	}

}

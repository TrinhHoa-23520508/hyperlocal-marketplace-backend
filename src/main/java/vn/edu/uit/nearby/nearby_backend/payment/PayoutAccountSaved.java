package vn.edu.uit.nearby.nearby_backend.payment;

import java.time.Instant;
import java.util.UUID;

/**
 * A user saved a payout account (A24, FR-PM-02). Moderation moves the user's seller
 * refunds that wait for an account to REQUESTED (FR-MD-07). Carries no account data.
 */
public record PayoutAccountSaved(UUID userId, Instant occurredAt) {

}

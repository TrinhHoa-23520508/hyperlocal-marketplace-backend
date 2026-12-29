package vn.edu.uit.nearby.nearby_backend.moderation;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * A seller refund moved or a reminder is due (FR-MD-07, SRS 1.2 {@code tab:events}).
 * Notification tells the parties and opens the dispute detail. Never carries account
 * data.
 *
 * @param status the refund's {@code tab:sm-seller-refund} state after the change
 * @param dueAt the seller's deadline while REQUESTED
 */
public record SellerRefundChanged(UUID refundId, UUID disputeId, UUID transactionId, UUID sellerId, UUID buyerId,
		long amount, String status, Stage stage, @Nullable Instant dueAt, Instant occurredAt) {

	/**
	 * What happened, which decides who is told.
	 */
	public enum Stage {

		/** New, the buyer has an account: the seller must pay by {@code dueAt}. */
		REQUESTED,

		/** New, the buyer must add a payout account first (A24). */
		ACCOUNT_NEEDED,

		/** The buyer added an account: the seller's deadline starts. */
		ACCOUNT_ADDED,

		SELLER_REMINDER, SENT, BUYER_REMINDER, COMPLETED, ESCALATED, EXTENDED, CLOSED

	}

}

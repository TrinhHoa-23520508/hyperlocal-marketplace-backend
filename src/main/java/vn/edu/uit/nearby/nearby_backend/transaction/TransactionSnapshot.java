package vn.edu.uit.nearby.nearby_backend.transaction;

import java.util.UUID;

/**
 * What other modules may know about a transaction: Payment (prices, parties, state,
 * hold), Chat and Reputation.
 *
 * @param status a {@code transactions.status} value, such as {@code ACCEPTED}
 * @param paymentMethod CASH, BANK_TRANSFER_QR or SAFE_PAYMENT
 * @param paymentStatus the copy Payment keeps here, {@code NONE} without a payment
 * @param onHold an open dispute holds it: no release and no payout (FR-PM-09)
 */
public record TransactionSnapshot(UUID id, UUID listingId, UUID buyerId, UUID sellerId, String status, long listPrice,
		long price, String paymentMethod, String paymentStatus, boolean onHold, long version) {

	public static final String ACCEPTED = "ACCEPTED";

	public static final String COMPLETED = "COMPLETED";

	public boolean isParty(UUID userId) {
		return buyerId.equals(userId) || sellerId.equals(userId);
	}

}

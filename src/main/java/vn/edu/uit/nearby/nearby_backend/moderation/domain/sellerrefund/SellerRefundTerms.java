package vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * What a SELLER_REFUND decision asks (FR-MD-07): the seller of the trade refunds the
 * whole amount the buyer paid directly.
 *
 * @param paymentId the VietQR payment, null for cash
 * @param amount {@code payments.amount}, or the trade price for cash
 */
public record SellerRefundTerms(UUID disputeId, UUID transactionId, @Nullable UUID paymentId, UUID sellerId,
		UUID buyerId, long amount) {

	public SellerRefundTerms {
		if (amount <= 0) {
			throw new IllegalArgumentException("A seller refund is positive");
		}
		if (sellerId.equals(buyerId)) {
			throw new IllegalArgumentException("The seller and the buyer differ");
		}
	}

}

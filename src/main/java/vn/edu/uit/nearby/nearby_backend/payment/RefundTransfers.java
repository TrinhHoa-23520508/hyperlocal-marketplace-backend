package vn.edu.uit.nearby.nearby_backend.payment;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * For Moderation (FR-MD-07, SRS 1.2): money that went straight from the buyer to the
 * seller (cash, VietQR) is refunded by the seller, not by the platform. Payment builds
 * the VietQR to the buyer's payout account and marks the VietQR payment once the refund
 * is done. Nothing goes to the ledger, which only records money the platform holds.
 */
public interface RefundTransfers {

	boolean hasPayoutAccount(UUID userId);

	/**
	 * @param memo the transfer memo, {@code HT-<code>}
	 * @return empty when the payee has no active payout account
	 * @throws vn.edu.uit.nearby.nearby_backend.shared.error.ServiceUnavailableException
	 * {@code PAYOUT_ACCOUNT_UNAVAILABLE} without {@code PAYMENT_AES_KEY}
	 */
	Optional<TransferQr> transferQrTo(UUID payeeId, long amount, String memo);

	/**
	 * Records that the seller refunded this payment; asking again changes nothing.
	 */
	void markSellerRefunded(UUID paymentId, Instant at);

	/**
	 * A VietQR to the payee's account and what the payer sees beside it; never the number
	 * in clear outside the QR string.
	 *
	 * @param maskedAccountNumber "•••• 6789"
	 */
	record TransferQr(String qrPayload, String bankName, String maskedAccountNumber, String accountHolderName,
			long amount, String transferMemo) {

	}

}

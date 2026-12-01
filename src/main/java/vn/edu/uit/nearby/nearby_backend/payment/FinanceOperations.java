package vn.edu.uit.nearby.nearby_backend.payment;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import vn.edu.uit.nearby.nearby_backend.shared.web.CursorPage;

/**
 * Finance operations of W08 (FR-AD-09, register PM-W2): the payment module's own admin
 * endpoints use it today; the Admin Console calls it once it exists. Account numbers are
 * always masked.
 */
public interface FinanceOperations {

	/**
	 * @param status a state of {@code tab:sm-payment}, null for all
	 */
	CursorPage<FinancePayment> payments(@Nullable String status, @Nullable String cursor, @Nullable Integer limit);

	/**
	 * @param status REFUND_PENDING, REFUNDED or REFUND_FAILED, null for all
	 */
	CursorPage<FinanceRefund> refunds(@Nullable String status, @Nullable String cursor, @Nullable Integer limit);

	/**
	 * A REFUND_FAILED refund starts again with a full set of attempts.
	 * @throws vn.edu.uit.nearby.nearby_backend.shared.error.ResourceNotFoundException
	 * {@code REFUND_NOT_FOUND}
	 * @throws vn.edu.uit.nearby.nearby_backend.shared.error.ConflictException
	 * {@code PAYMENT_STATUS_CONFLICT} unless it is REFUND_FAILED
	 */
	FinanceRefund retryRefund(UUID refundId, UUID financeUserId);

	/**
	 * Collects every PENDING payout that is due, whose seller has a payout account past
	 * its 24-hour lock, into one manual batch (PROCESSING).
	 */
	PayoutBatch createPayoutBatch(UUID financeUserId);

	/**
	 * @throws vn.edu.uit.nearby.nearby_backend.shared.error.ResourceNotFoundException
	 * {@code PAYOUT_BATCH_NOT_FOUND}
	 */
	PayoutBatch payoutBatch(String batchRef);

	/**
	 * The batch's PROCESSING payouts become PAID ({@code PayoutPaid}).
	 */
	PayoutBatch markPayoutBatchPaid(String batchRef, UUID financeUserId);

	/**
	 * The bank refused one payout of a batch: FAILED ({@code PayoutFailed}).
	 */
	void markPayoutFailed(UUID payoutId, String reason, UUID financeUserId);

	record FinancePayment(UUID paymentId, UUID transactionId, UUID buyerId, UUID sellerId, String method, String status,
			@Nullable String provider, long amount, long fee, long total, @Nullable String gatewayOrderId,
			@Nullable String gatewayTxnId, Instant createdAt) {

	}

	record FinanceRefund(UUID refundId, UUID paymentId, UUID transactionId, long amount, String reason, String status,
			int attemptCount, @Nullable Instant nextRetryAt, @Nullable String lastError, @Nullable UUID requestedBy,
			Instant createdAt) {

	}

	/**
	 * @param lines one line per payout with the masked account only
	 */
	record PayoutBatch(String batchRef, int payoutCount, long totalAmount, List<PayoutLine> lines) {

	}

	record PayoutLine(UUID payoutId, UUID sellerId, String bankName, String bankBin, String accountHolderName,
			String maskedAccountNumber, long amount, String status) {

	}

}

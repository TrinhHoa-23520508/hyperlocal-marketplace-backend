package vn.edu.uit.nearby.nearby_backend.transaction;

import java.util.UUID;

/**
 * For Payment (decision D1): keeps the copy of the current payment state on the
 * transaction ({@code transactions.payment_status}), so Transaction never depends on
 * Payment. Joins the caller's database transaction.
 */
public interface TransactionPaymentStatus {

	/**
	 * @param paymentStatus {@code NONE} or a state of {@code tab:sm-payment}, such as
	 * {@code SUCCEEDED_HELD}
	 * @throws vn.edu.uit.nearby.nearby_backend.shared.error.ResourceNotFoundException
	 * {@code TRANSACTION_NOT_FOUND}
	 */
	void record(UUID transactionId, String paymentStatus);

}

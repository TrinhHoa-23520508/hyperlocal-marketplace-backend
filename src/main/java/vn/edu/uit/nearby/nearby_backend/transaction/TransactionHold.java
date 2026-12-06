package vn.edu.uit.nearby.nearby_backend.transaction;

import java.util.UUID;

/**
 * For Moderation (registers TX-W1..TX-W3): an open dispute holds an ACCEPTED transaction,
 * stopping the 72-hour and 7-day timers and the release of held money (FR-TX-09,
 * FR-PM-09); the end of the dispute resumes it with every deadline moved by the time on
 * hold. Both calls join the caller's database transaction and are idempotent.
 */
public interface TransactionHold {

	/**
	 * @throws vn.edu.uit.nearby.nearby_backend.shared.error.ResourceNotFoundException
	 * {@code TRANSACTION_NOT_FOUND}
	 * @throws vn.edu.uit.nearby.nearby_backend.shared.error.ConflictException
	 * {@code TRANSACTION_NOT_ACCEPTED} when it is not ACCEPTED
	 */
	void hold(UUID transactionId, UUID moderatorOrReporterId, String reason);

	void resume(UUID transactionId, UUID moderatorId, String reason);

}

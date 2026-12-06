package vn.edu.uit.nearby.nearby_backend.transaction;

import java.util.Optional;
import java.util.UUID;

/**
 * Read access for Payment, Chat and Reputation (register ID-W2 for the completed count).
 */
public interface TransactionLookup {

	Optional<TransactionSnapshot> find(UUID transactionId);

	/**
	 * COMPLETED transactions in which the user was buyer or seller, for profiles
	 * (FR-ID-12).
	 */
	long completedCount(UUID userId);

	/**
	 * The same count per role, for the reputation tier (FR-RP-08) and
	 * {@code user_trade_stats} (reputation plan D4).
	 */
	CompletedCounts completedCounts(UUID userId);

}

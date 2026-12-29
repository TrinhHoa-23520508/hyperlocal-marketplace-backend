package vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute;

import java.util.EnumSet;
import java.util.Set;

/**
 * {@code disputes.resolution_actions} (FR-MD-07, UC-AD-06 step 7, SRS 1.2). REFUND and
 * RELEASE move money the platform holds and need a Finance approval by another person
 * (plan D7, R13). SELLER_REFUND asks the seller to refund money paid to them directly and
 * CANCEL_TRADE cancels an unpaid trade; neither moves money through the platform, so they
 * apply at once (UC-AD-06 A5, A6).
 */
public enum DisputeAction {

	REFUND, RELEASE, SELLER_REFUND, CANCEL_TRADE, RESTORE_SCORE, HIDE_REVIEW, APPLY_PENALTY;

	private static final Set<DisputeAction> SETTLEMENTS = EnumSet.of(REFUND, RELEASE, SELLER_REFUND, CANCEL_TRADE);

	public boolean movesMoney() {
		return this == REFUND || this == RELEASE;
	}

	/**
	 * Settles the money or the trade; at most one per decision.
	 */
	public boolean settlesTrade() {
		return SETTLEMENTS.contains(this);
	}

}

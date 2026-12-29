package vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * {@code seller_refunds.status}, SRS table {@code tab:sm-seller-refund} (FR-MD-07).
 */
public enum SellerRefundStatus {

	WAITING_ACCOUNT, REQUESTED, SENT, ESCALATED, COMPLETED, CLOSED;

	private static final Map<SellerRefundStatus, Set<SellerRefundStatus>> NEXT = Map.of(WAITING_ACCOUNT,
			EnumSet.of(REQUESTED, SENT, CLOSED), REQUESTED, EnumSet.of(SENT, ESCALATED), SENT,
			EnumSet.of(COMPLETED, ESCALATED), ESCALATED, EnumSet.of(SENT, REQUESTED, COMPLETED, CLOSED));

	private static final Set<SellerRefundStatus> OPEN = EnumSet.of(WAITING_ACCOUNT, REQUESTED, SENT, ESCALATED);

	public boolean canMoveTo(SellerRefundStatus target) {
		return NEXT.getOrDefault(this, Set.of()).contains(target);
	}

	/**
	 * Still owed: blocks the seller's account deletion (FR-ID-16).
	 */
	public boolean isOpen() {
		return OPEN.contains(this);
	}

	public static Set<SellerRefundStatus> openStatuses() {
		return EnumSet.copyOf(OPEN);
	}

}

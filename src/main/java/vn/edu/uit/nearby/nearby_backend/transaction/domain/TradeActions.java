package vn.edu.uit.nearby.nearby_backend.transaction.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The buttons A22 shows to one party: the commands {@link Transaction} would accept right
 * now. The server still checks every command; this only spares the app from repeating the
 * rules of {@code tab:sm-tx}.
 */
public final class TradeActions {

	public static final String ACCEPT = "ACCEPT";

	public static final String REJECT = "REJECT";

	public static final String WITHDRAW = "WITHDRAW";

	public static final String CONFIRM_HANDOVER = "CONFIRM_HANDOVER";

	public static final String CONFIRM_RECEIPT = "CONFIRM_RECEIPT";

	public static final String MARK_SOLD = "MARK_SOLD";

	public static final String DENY_SALE = "DENY_SALE";

	public static final String CANCEL = "CANCEL";

	public static final String PROPOSE_APPOINTMENT = "PROPOSE_APPOINTMENT";

	private TradeActions() {
	}

	public static List<String> available(Transaction t, TradeRole role, Instant now, TradeTimings timings) {
		List<String> actions = new ArrayList<>();
		if (t.getStatus() == TransactionStatus.OFFERED) {
			boolean live = t.getExpiresAt() == null || now.isBefore(t.getExpiresAt());
			if (role == TradeRole.SELLER && live) {
				actions.add(ACCEPT);
				actions.add(REJECT);
			}
			if (role == TradeRole.BUYER) {
				actions.add(WITHDRAW);
			}
			return actions;
		}
		if (t.getStatus() != TransactionStatus.ACCEPTED || t.isOnHold()) {
			return actions;
		}
		if (role == TradeRole.SELLER) {
			addIf(actions, t.getSellerConfirmedAt() == null, CONFIRM_HANDOVER);
			addIf(actions, t.getSaleMarkedAt() == null, MARK_SOLD);
		}
		else {
			addIf(actions, t.getBuyerConfirmedAt() == null, CONFIRM_RECEIPT);
			Instant markedAt = t.getSaleMarkedAt();
			addIf(actions, markedAt != null && t.getBuyerConfirmedAt() == null
					&& now.isBefore(markedAt.plus(timings.saleDenyWindow())), DENY_SALE);
		}
		addIf(actions, !t.hasConfirmation(), CANCEL);
		actions.add(PROPOSE_APPOINTMENT);
		return actions;
	}

	private static void addIf(List<String> actions, boolean condition, String action) {
		if (condition) {
			actions.add(action);
		}
	}

}

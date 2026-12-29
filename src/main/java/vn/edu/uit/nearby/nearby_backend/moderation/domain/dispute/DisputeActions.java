package vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import vn.edu.uit.nearby.nearby_backend.shared.constant.ErrorCodes;
import vn.edu.uit.nearby.nearby_backend.shared.error.UnprocessableRequestException;

/**
 * The actions of one dispute decision, checked against the dispute type (plan R19, SRS
 * 1.2 FR-MD-07): at most one of REFUND, RELEASE, SELLER_REFUND and CANCEL_TRADE, those
 * only where money or a trade is at stake, HIDE_REVIEW only on a REVIEW dispute.
 */
public record DisputeActions(Set<DisputeAction> actions) {

	public DisputeActions {
		actions = Set.copyOf(actions);
	}

	/**
	 * @throws UnprocessableRequestException 422 {@code INVALID_DISPUTE_ACTION}
	 */
	public static DisputeActions forType(DisputeType type, Set<DisputeAction> actions) {
		if (actions.stream().filter(DisputeAction::settlesTrade).count() > 1) {
			throw invalid("REFUND, RELEASE, SELLER_REFUND and CANCEL_TRADE exclude each other.", type);
		}
		if (!type.involvesMoney() && actions.stream().anyMatch(DisputeAction::settlesTrade)) {
			throw invalid("A " + type.name() + " dispute has no money or trade to settle.", type);
		}
		if (type != DisputeType.REVIEW && actions.contains(DisputeAction.HIDE_REVIEW)) {
			throw invalid("HIDE_REVIEW applies only to a REVIEW dispute.", type);
		}
		return new DisputeActions(actions);
	}

	/**
	 * {@link #forType} plus SRS 1.2 FR-MD-07: the seller refunds only a dispute upheld
	 * for the buyer.
	 * @throws UnprocessableRequestException 422 {@code INVALID_DISPUTE_ACTION}
	 */
	public static DisputeActions forDecision(DisputeType type, DisputeOutcome outcome, Set<DisputeAction> actions) {
		DisputeActions checked = forType(type, actions);
		if (outcome != DisputeOutcome.UPHELD && checked.contains(DisputeAction.SELLER_REFUND)) {
			throw invalid("SELLER_REFUND needs the outcome UPHELD.", type);
		}
		return checked;
	}

	static DisputeActions fromColumn(String @Nullable [] column) {
		Set<DisputeAction> actions = EnumSet.noneOf(DisputeAction.class);
		if (column != null) {
			Arrays.stream(column).map(DisputeAction::valueOf).forEach(actions::add);
		}
		return new DisputeActions(actions);
	}

	public boolean movesMoney() {
		return actions.stream().anyMatch(DisputeAction::movesMoney);
	}

	/**
	 * @return the action that settles the money or the trade, if any
	 */
	public Optional<DisputeAction> settlement() {
		return actions.stream().filter(DisputeAction::settlesTrade).findFirst();
	}

	public boolean contains(DisputeAction action) {
		return actions.contains(action);
	}

	String[] toColumn() {
		return actions.stream().sorted().map(DisputeAction::name).toArray(String[]::new);
	}

	private static UnprocessableRequestException invalid(String message, DisputeType type) {
		return new UnprocessableRequestException(ErrorCodes.INVALID_DISPUTE_ACTION, message,
				Map.of("type", type.name()));
	}

}

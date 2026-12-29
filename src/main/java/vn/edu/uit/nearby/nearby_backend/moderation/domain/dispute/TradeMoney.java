package vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import vn.edu.uit.nearby.nearby_backend.shared.constant.ErrorCodes;
import vn.edu.uit.nearby.nearby_backend.shared.error.ConflictException;
import vn.edu.uit.nearby.nearby_backend.shared.error.InvalidRequestException;

/**
 * Where the money of a disputed trade is, and which settling action fits it (SRS 1.2
 * FR-MD-07 "Hành vi hệ thống" a-c, UC-AD-06 E3, E5, E6). Built from the trade and its
 * newest payment; CASH has no payment row.
 *
 * @param tradeStatus a {@code tab:sm-transaction} state
 * @param price the trade price, what a cash buyer paid
 * @param paymentMethod BANK_TRANSFER_QR or SAFE_PAYMENT, null without a payment row
 * @param paymentStatus a {@code tab:sm-payment} state, null without a payment row
 */
public record TradeMoney(String tradeStatus, long price, @Nullable UUID paymentId, @Nullable String paymentMethod,
		@Nullable String paymentStatus, long paymentAmount) {

	static final String ACCEPTED = "ACCEPTED";

	static final String COMPLETED = "COMPLETED";

	static final String VIETQR = "BANK_TRANSFER_QR";

	static final String SAFE_PAYMENT = "SAFE_PAYMENT";

	static final String HELD = "SUCCEEDED_HELD";

	static final String RELEASED = "RELEASED";

	static final String SELLER_CONFIRMED = "CONFIRMED_BY_SELLER";

	static final String QR_ISSUED = "QR_ISSUED";

	private static final Set<String> SAFE_PAYMENT_WITH_MONEY = Set.of("PENDING", HELD, RELEASED, "REFUND_PENDING",
			"REFUNDED", "REFUND_FAILED");

	private static final String NONE = "NONE";

	public static TradeMoney withoutPayment(String tradeStatus, long price) {
		return new TradeMoney(tradeStatus, price, null, null, null, 0);
	}

	public boolean isTradeAccepted() {
		return ACCEPTED.equals(tradeStatus);
	}

	/**
	 * REFUND returns money the platform holds (Safe Payment SUCCEEDED_HELD).
	 * @throws ConflictException 409 {@code PAYMENT_ALREADY_RELEASED} (E3),
	 * {@code NO_HELD_MONEY} (E5)
	 */
	public void requireHeldForRefund() {
		if (RELEASED.equals(paymentStatus)) {
			throw new ConflictException(ErrorCodes.PAYMENT_ALREADY_RELEASED,
					"The money was already paid out to the seller.", Map.of("paymentId", String.valueOf(paymentId)));
		}
		if (!HELD.equals(paymentStatus)) {
			throw new ConflictException(ErrorCodes.NO_HELD_MONEY,
					"Nearby holds no money for this trade; choose SELLER_REFUND or CANCEL_TRADE.",
					Map.of("paymentStatus", paymentStatus == null ? NONE : paymentStatus));
		}
	}

	/**
	 * SELLER_REFUND: the seller received the money directly. A confirmed VietQR, or cash
	 * on a COMPLETED trade, counts as received; otherwise the moderator must have checked
	 * the evidence that the buyer paid.
	 * @param buyerPaymentVerified the moderator's "Đã xác minh người mua đã trả tiền"
	 * @return the payment to mark and the whole amount to refund
	 * @throws ConflictException 409 {@code DISPUTE_ACTION_NOT_APPLICABLE} (E6)
	 * @throws InvalidRequestException 400 {@code VALIDATION_FAILED} on
	 * {@code buyerPaymentVerified}
	 */
	public SellerRefundAmount sellerRefund(boolean buyerPaymentVerified) {
		if (SAFE_PAYMENT.equals(paymentMethod) && SAFE_PAYMENT_WITH_MONEY.contains(paymentStatus)) {
			throw notApplicable(DisputeAction.SELLER_REFUND, "SAFE_PAYMENT");
		}
		boolean vietQr = VIETQR.equals(paymentMethod)
				&& (SELLER_CONFIRMED.equals(paymentStatus) || QR_ISSUED.equals(paymentStatus));
		long amount = vietQr ? paymentAmount : price;
		if (amount <= 0) {
			throw notApplicable(DisputeAction.SELLER_REFUND, "NOTHING_PAID");
		}
		boolean received = vietQr ? SELLER_CONFIRMED.equals(paymentStatus) : COMPLETED.equals(tradeStatus);
		if (!received && !buyerPaymentVerified) {
			throw InvalidRequestException.invalidField("buyerPaymentVerified",
					"the system cannot tell that the buyer paid; confirm it from the evidence");
		}
		return new SellerRefundAmount(vietQr ? paymentId : null, amount);
	}

	/**
	 * CANCEL_TRADE: an ACCEPTED trade with no money held and no transfer confirmed.
	 * @throws ConflictException 409 {@code DISPUTE_ACTION_NOT_APPLICABLE} (E6)
	 */
	public void requireCancellable() {
		if (!isTradeAccepted()) {
			throw notApplicable(DisputeAction.CANCEL_TRADE, "TRANSACTION_NOT_ACCEPTED");
		}
		if (HELD.equals(paymentStatus)) {
			throw notApplicable(DisputeAction.CANCEL_TRADE, "MONEY_HELD");
		}
		if (SELLER_CONFIRMED.equals(paymentStatus)) {
			throw notApplicable(DisputeAction.CANCEL_TRADE, "SELLER_CONFIRMED_PAYMENT");
		}
	}

	private ConflictException notApplicable(DisputeAction action, String reason) {
		return new ConflictException(ErrorCodes.DISPUTE_ACTION_NOT_APPLICABLE,
				action.name() + " does not fit where the money is (" + reason + ").",
				Map.of("action", action.name(), "reason", reason, "tradeStatus", tradeStatus, "paymentStatus",
						paymentStatus == null ? NONE : paymentStatus));
	}

	/**
	 * @param paymentId the VietQR payment, null for cash
	 */
	public record SellerRefundAmount(@Nullable UUID paymentId, long amount) {

	}

}

package vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute.TradeMoney.SellerRefundAmount;

@DisplayName("SRS 1.2 FR-MD-07 a-c: settling actions against where the money is (UC-AD-06 A5, A6, E5, E6)")
class TradeMoneyAndActionsTests {

	private static final UUID PAYMENT = UUID.randomUUID();

	private static TradeMoney money(String trade, String method, String status) {
		return new TradeMoney(trade, 450_000, PAYMENT, method, status, 450_000);
	}

	@Test
	@DisplayName("REFUND needs SUCCEEDED_HELD; RELEASED is 409 PAYMENT_ALREADY_RELEASED, the rest 409 NO_HELD_MONEY")
	void refundNeedsHeldMoney() {
		assertThatCode(() -> money("COMPLETED", "SAFE_PAYMENT", "SUCCEEDED_HELD").requireHeldForRefund())
			.doesNotThrowAnyException();
		assertThatThrownBy(() -> money("COMPLETED", "SAFE_PAYMENT", "RELEASED").requireHeldForRefund())
			.hasFieldOrPropertyWithValue("code", "PAYMENT_ALREADY_RELEASED");
		assertThatThrownBy(() -> money("COMPLETED", "BANK_TRANSFER_QR", "CONFIRMED_BY_SELLER").requireHeldForRefund())
			.hasFieldOrPropertyWithValue("code", "NO_HELD_MONEY");
		assertThatThrownBy(() -> TradeMoney.withoutPayment("COMPLETED", 450_000).requireHeldForRefund())
			.hasFieldOrPropertyWithValue("code", "NO_HELD_MONEY");
	}

	@Test
	@DisplayName("SELLER_REFUND: a confirmed VietQR refunds the payment amount and marks that payment")
	void confirmedVietQr() {
		assertThat(money("ACCEPTED", "BANK_TRANSFER_QR", "CONFIRMED_BY_SELLER").sellerRefund(false))
			.isEqualTo(new SellerRefundAmount(PAYMENT, 450_000));
	}

	@Test
	@DisplayName("SELLER_REFUND: cash of a COMPLETED trade counts as received; the amount is the trade price")
	void completedCash() {
		assertThat(TradeMoney.withoutPayment("COMPLETED", 2_000).sellerRefund(false))
			.isEqualTo(new SellerRefundAmount(null, 2_000));
	}

	@ParameterizedTest(name = "{0} / {1} {2} needs buyerPaymentVerified")
	@CsvSource({ "ACCEPTED, BANK_TRANSFER_QR, QR_ISSUED", "CANCELLED, BANK_TRANSFER_QR, QR_ISSUED",
			"ACCEPTED, BANK_TRANSFER_QR, VOIDED", "ACCEPTED, SAFE_PAYMENT, EXPIRED" })
	@DisplayName("SELLER_REFUND: an unconfirmed VietQR or cash before completion needs the moderator's check")
	void unknownPaymentNeedsCheck(String trade, String method, String status) {
		TradeMoney money = money(trade, method, status);

		assertThatThrownBy(() -> money.sellerRefund(false)).hasFieldOrPropertyWithValue("code", "VALIDATION_FAILED");
		assertThat(money.sellerRefund(true).amount()).isEqualTo(450_000);
	}

	@ParameterizedTest(name = "Safe Payment {0}")
	@CsvSource({ "PENDING", "SUCCEEDED_HELD", "RELEASED", "REFUND_PENDING", "REFUNDED", "REFUND_FAILED" })
	@DisplayName("SELLER_REFUND never applies to Safe Payment money: 409 DISPUTE_ACTION_NOT_APPLICABLE")
	void safePaymentIsNotSellerRefund(String status) {
		assertThatThrownBy(() -> money("COMPLETED", "SAFE_PAYMENT", status).sellerRefund(true))
			.hasFieldOrPropertyWithValue("code", "DISPUTE_ACTION_NOT_APPLICABLE");
	}

	@Test
	@DisplayName("SELLER_REFUND of a free item has nothing to refund")
	void freeItem() {
		assertThatThrownBy(() -> TradeMoney.withoutPayment("COMPLETED", 0).sellerRefund(true))
			.hasFieldOrPropertyWithValue("code", "DISPUTE_ACTION_NOT_APPLICABLE");
	}

	@Test
	@DisplayName("CANCEL_TRADE: ACCEPTED without held or confirmed money; otherwise 409 DISPUTE_ACTION_NOT_APPLICABLE")
	void cancelTrade() {
		assertThatCode(() -> TradeMoney.withoutPayment("ACCEPTED", 450_000).requireCancellable())
			.doesNotThrowAnyException();
		assertThatCode(() -> money("ACCEPTED", "BANK_TRANSFER_QR", "QR_ISSUED").requireCancellable())
			.doesNotThrowAnyException();
		assertThatThrownBy(() -> TradeMoney.withoutPayment("COMPLETED", 450_000).requireCancellable())
			.hasFieldOrPropertyWithValue("code", "DISPUTE_ACTION_NOT_APPLICABLE");
		assertThatThrownBy(() -> money("ACCEPTED", "SAFE_PAYMENT", "SUCCEEDED_HELD").requireCancellable())
			.hasFieldOrPropertyWithValue("code", "DISPUTE_ACTION_NOT_APPLICABLE");
		assertThatThrownBy(() -> money("ACCEPTED", "BANK_TRANSFER_QR", "CONFIRMED_BY_SELLER").requireCancellable())
			.hasFieldOrPropertyWithValue("code", "DISPUTE_ACTION_NOT_APPLICABLE");
	}

	@Test
	@DisplayName("REFUND, RELEASE, SELLER_REFUND, CANCEL_TRADE exclude each other: 422 INVALID_DISPUTE_ACTION")
	void settlementsExcludeEachOther() {
		assertThatThrownBy(() -> DisputeActions.forType(DisputeType.PAYMENT,
				Set.of(DisputeAction.SELLER_REFUND, DisputeAction.CANCEL_TRADE)))
			.hasFieldOrPropertyWithValue("code", "INVALID_DISPUTE_ACTION");
		assertThatThrownBy(() -> DisputeActions.forType(DisputeType.TRANSACTION,
				Set.of(DisputeAction.REFUND, DisputeAction.SELLER_REFUND)))
			.hasFieldOrPropertyWithValue("code", "INVALID_DISPUTE_ACTION");
		assertThatThrownBy(() -> DisputeActions.forType(DisputeType.REVIEW, Set.of(DisputeAction.CANCEL_TRADE)))
			.hasFieldOrPropertyWithValue("code", "INVALID_DISPUTE_ACTION");
	}

	@Test
	@DisplayName("SELLER_REFUND needs UPHELD and never waits for Finance; CANCEL_TRADE neither")
	void sellerRefundOutcome() {
		assertThatThrownBy(() -> DisputeActions.forDecision(DisputeType.PAYMENT, DisputeOutcome.REJECTED,
				Set.of(DisputeAction.SELLER_REFUND)))
			.hasFieldOrPropertyWithValue("code", "INVALID_DISPUTE_ACTION");
		DisputeActions upheld = DisputeActions.forDecision(DisputeType.PAYMENT, DisputeOutcome.UPHELD,
				Set.of(DisputeAction.SELLER_REFUND, DisputeAction.APPLY_PENALTY));
		assertThat(upheld.movesMoney()).isFalse();
		assertThat(upheld.settlement()).contains(DisputeAction.SELLER_REFUND);
		assertThat(DisputeActions.forType(DisputeType.NO_SHOW, Set.of(DisputeAction.CANCEL_TRADE)).movesMoney())
			.isFalse();
	}

}

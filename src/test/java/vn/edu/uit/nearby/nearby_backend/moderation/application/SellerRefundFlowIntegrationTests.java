package vn.edu.uit.nearby.nearby_backend.moderation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.edu.uit.nearby.nearby_backend.moderation.application.DisputeService.AdminDisputeView;
import vn.edu.uit.nearby.nearby_backend.moderation.application.DisputeService.Decision;
import vn.edu.uit.nearby.nearby_backend.moderation.application.DisputeService.OpenDispute;
import vn.edu.uit.nearby.nearby_backend.moderation.application.DisputeService.QueueFilter;
import vn.edu.uit.nearby.nearby_backend.moderation.application.SellerRefundService.SellerRefundView;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute.DisputeAction;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute.DisputeOutcome;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute.DisputeStatus;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute.DisputeType;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.EscalationReason;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.RefundCompletion;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundMethod;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundStatus;
import vn.edu.uit.nearby.nearby_backend.payment.RefundTransfers.TransferQr;
import vn.edu.uit.nearby.nearby_backend.payment.application.PayoutAccountService;
import vn.edu.uit.nearby.nearby_backend.payment.application.PayoutAccountService.SaveAccount;
import vn.edu.uit.nearby.nearby_backend.shared.constant.ErrorCodes;
import vn.edu.uit.nearby.nearby_backend.shared.error.BusinessException;
import vn.edu.uit.nearby.nearby_backend.support.IntegrationTest;

/**
 * SRS 1.2 FR-MD-07 b / UC-AD-06 A5-A7: a seller refunds money Nearby never held, end to
 * end against PostgreSQL with the real payment facade, job and notifications.
 */
@IntegrationTest
@DisplayName("Seller refund flow (tab:sm-seller-refund, UC-AD-06 A5-A7)")
class SellerRefundFlowIntegrationTests extends ModerationTestSupport {

	private static final Duration ASYNC = Duration.ofSeconds(10);

	@Autowired
	DisputeService disputes;

	@Autowired
	SellerRefundService refunds;

	@Autowired
	SellerRefundJobs jobs;

	@Autowired
	PayoutAccountService accounts;

	private final UUID staff = UUID.randomUUID();

	private record Trade(UUID buyer, UUID seller, UUID transactionId, UUID disputeId) {
	}

	private Trade disputed(String status) {
		UUID buyer = user();
		UUID seller = user();
		UUID transactionId = transaction(buyer, seller, status);
		UUID disputeId = disputes
			.open(new OpenDispute(buyer, DisputeType.TRANSACTION, transactionId, null, null, "ITEM_NOT_AS_DESCRIBED",
					"Máy không lên nguồn", List.of()))
			.id();
		return new Trade(buyer, seller, transactionId, disputeId);
	}

	private AdminDisputeView decide(Trade trade, Set<DisputeAction> actions, boolean verified) {
		long version = disputes.claim(moderator, trade.disputeId(), disputes.detail(trade.disputeId()).version())
			.version();
		return disputes.decide(trade.disputeId(),
				new Decision(moderator, version, DisputeOutcome.UPHELD, actions, "Người bán phải hoàn tiền", verified));
	}

	private void addAccount(UUID userId) {
		accounts.save(new SaveAccount(userId, "970436", "0123456789", "Nguyen Van A", PASSWORD));
	}

	private SellerRefundView refundOf(Trade trade) {
		return refunds.ofDispute(trade.disputeId()).orElseThrow();
	}

	private long refundNotices(UUID recipient) {
		return jdbc.sql("""
				SELECT count(*) FROM notifications
				WHERE recipient_id = :id AND type = 'DISPUTE_UPDATE' AND body LIKE '%hoàn%'""")
			.param("id", recipient)
			.query(Long.class)
			.single();
	}

	private Instant seconds(Instant instant) {
		return instant.truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
	}

	@Test
	@DisplayName("A5: VietQR confirmed by the seller → REQUESTED at once, no Finance; QR to the buyer's account; "
			+ "seller reports with a photo, buyer confirms → COMPLETED and the payment is marked")
	void happyPath() {
		Trade trade = disputed("COMPLETED");
		UUID paymentId = confirmedQrPayment(trade.transactionId());
		addAccount(trade.buyer());

		AdminDisputeView resolved = decide(trade, Set.of(DisputeAction.SELLER_REFUND), false);

		assertThat(resolved.status()).isEqualTo(DisputeStatus.RESOLVED_UPHELD);
		assertThat(resolved.proposal()).isNull();
		SellerRefundView requested = refundOf(trade);
		assertThat(requested.status()).isEqualTo(SellerRefundStatus.REQUESTED);
		assertThat(requested.amount()).isEqualTo(PRICE);
		assertThat(requested.dueAt()).isNotNull();

		TransferQr qr = refunds.qr(trade.seller(), trade.disputeId());
		assertThat(qr.amount()).isEqualTo(PRICE);
		assertThat(qr.transferMemo()).isEqualTo(requested.transferMemo());
		assertThat(qr.maskedAccountNumber()).endsWith("6789").doesNotContain("012345");
		assertThat(catchThrowableOfType(BusinessException.class, () -> refunds.qr(trade.buyer(), trade.disputeId()))
			.getCode()).isEqualTo(ErrorCodes.ACCESS_DENIED);

		refunds.reportSent(trade.seller(), trade.disputeId(), SellerRefundMethod.BANK_TRANSFER,
				List.of(readyImage(trade.seller())));
		SellerRefundView completed = refunds.confirm(trade.buyer(), trade.disputeId());

		assertThat(completed.status()).isEqualTo(SellerRefundStatus.COMPLETED);
		assertThat(completed.completion()).isEqualTo(RefundCompletion.BUYER_CONFIRMED);
		assertThat(completed.proofUrls()).hasSize(1);
		assertThat(jdbc.sql("SELECT seller_refunded_at IS NOT NULL FROM payments WHERE id = :id")
			.param("id", paymentId)
			.query(Boolean.class)
			.single()).isTrue();
		await().atMost(ASYNC).until(() -> refundNotices(trade.seller()) >= 1 && refundNotices(trade.buyer()) >= 2);
	}

	@Test
	@DisplayName("A5: a stranger sees no refund (404); the buyer cannot report it sent")
	void partiesOnly() {
		Trade trade = disputed("COMPLETED");
		addAccount(trade.buyer());
		decide(trade, Set.of(DisputeAction.SELLER_REFUND), false);

		assertThat(catchThrowableOfType(BusinessException.class, () -> refunds.confirm(user(), trade.disputeId()))
			.getCode()).isEqualTo(ErrorCodes.SELLER_REFUND_NOT_FOUND);
		assertThat(catchThrowableOfType(BusinessException.class, () -> refunds.reportSent(trade.buyer(),
				trade.disputeId(), SellerRefundMethod.CASH, List.of(readyImage(trade.buyer()))))
			.getCode()).isEqualTo(ErrorCodes.ACCESS_DENIED);
		assertThat(
				catchThrowableOfType(BusinessException.class, () -> refunds.confirm(trade.buyer(), trade.disputeId()))
					.getCode())
			.isEqualTo(ErrorCodes.SELLER_REFUND_STATE_CONFLICT);
	}

	@Test
	@DisplayName("buyer without an account: WAITING_ACCOUNT; saving one (PayoutAccountSaved) starts the deadline")
	void waitsForTheAccount() {
		Trade trade = disputed("COMPLETED");
		decide(trade, Set.of(DisputeAction.SELLER_REFUND), false);
		assertThat(refundOf(trade).status()).isEqualTo(SellerRefundStatus.WAITING_ACCOUNT);
		assertThat(catchThrowableOfType(BusinessException.class, () -> refunds.qr(trade.seller(), trade.disputeId()))
			.getCode()).isEqualTo(ErrorCodes.SELLER_REFUND_STATE_CONFLICT);

		addAccount(trade.buyer());

		await().atMost(ASYNC).until(() -> refundOf(trade).status() == SellerRefundStatus.REQUESTED);
		assertThat(refundOf(trade).dueAt()).isNotNull();
	}

	@Test
	@DisplayName("A6 + A5: cash on an ACCEPTED trade needs buyerPaymentVerified, then cancels the trade")
	void cashOnAcceptedTrade() {
		Trade trade = disputed("ACCEPTED");
		addAccount(trade.buyer());

		assertThat(catchThrowableOfType(BusinessException.class,
				() -> decide(trade, Set.of(DisputeAction.SELLER_REFUND), false))
			.getCode()).isEqualTo(ErrorCodes.VALIDATION_FAILED);
		long version = disputes.detail(trade.disputeId()).version();
		disputes.decide(trade.disputeId(), new Decision(moderator, version, DisputeOutcome.UPHELD,
				Set.of(DisputeAction.SELLER_REFUND), "Đã xem biên nhận", true));

		assertThat(transactionStatus(trade.transactionId())).isEqualTo("CANCELLED");
		assertThat(refundOf(trade).status()).isEqualTo(SellerRefundStatus.REQUESTED);
	}

	@Test
	@DisplayName("E5: REFUND of a confirmed VietQR is 409 NO_HELD_MONEY; E6: SELLER_REFUND of held money is 409")
	void refusesTheWrongAction() {
		Trade qr = disputed("COMPLETED");
		confirmedQrPayment(qr.transactionId());
		assertThat(catchThrowableOfType(BusinessException.class, () -> decide(qr, Set.of(DisputeAction.REFUND), false))
			.getCode()).isEqualTo(ErrorCodes.NO_HELD_MONEY);

		Trade held = disputed("COMPLETED");
		heldPayment(held.transactionId());
		assertThat(catchThrowableOfType(BusinessException.class,
				() -> decide(held, Set.of(DisputeAction.SELLER_REFUND), true))
			.getCode()).isEqualTo(ErrorCodes.DISPUTE_ACTION_NOT_APPLICABLE);
		assertThat(refunds.ofDispute(held.disputeId())).isEmpty();
	}

	@Test
	@DisplayName("A6: CANCEL_TRADE cancels an ACCEPTED trade without paid money and needs no Finance")
	void cancelsTheTrade() {
		Trade trade = disputed("ACCEPTED");

		AdminDisputeView resolved = decide(trade, Set.of(DisputeAction.CANCEL_TRADE), false);

		assertThat(resolved.status()).isEqualTo(DisputeStatus.RESOLVED_UPHELD);
		assertThat(transactionStatus(trade.transactionId())).isEqualTo("CANCELLED");
		assertThat(refunds.ofDispute(trade.disputeId())).isEmpty();
	}

	@Test
	@DisplayName("job: overdue → ESCALATED (OVERDUE) and listed under sellerRefundAttention; a second run "
			+ "changes nothing; A7 extend once then complete, audited")
	void jobAndAdmin() {
		Trade trade = disputed("COMPLETED");
		addAccount(trade.buyer());
		decide(trade, Set.of(DisputeAction.SELLER_REFUND), false);
		Instant overdue = refundOf(trade).dueAt().plusSeconds(1);

		jobs.advanceAt(overdue);
		jobs.advanceAt(overdue);

		SellerRefundView escalated = refundOf(trade);
		assertThat(escalated.status()).isEqualTo(SellerRefundStatus.ESCALATED);
		assertThat(escalated.escalationReason()).isEqualTo(EscalationReason.OVERDUE);
		assertThat(disputes.page(new QueueFilter(null, null, false, true), null, 100).items())
			.extracting(AdminDisputeView::id)
			.contains(trade.disputeId());
		assertThat(disputes.detail(trade.disputeId()).sellerRefundStatus()).isEqualTo(SellerRefundStatus.ESCALATED);
		assertThat(refunds.pendingObligations(trade.seller())).containsExactly("SELLER_REFUND_PENDING");

		assertThat(catchThrowableOfType(BusinessException.class,
				() -> refunds.extend(staff, trade.disputeId(), escalated.version() + 5, "Người bán xin thêm"))
			.getCode()).isEqualTo(ErrorCodes.VERSION_CONFLICT);
		SellerRefundView extended = refunds.extend(staff, trade.disputeId(), escalated.version(), "Người bán xin thêm");
		assertThat(extended.status()).isEqualTo(SellerRefundStatus.REQUESTED);
		assertThat(extended.extensionUsed()).isTrue();

		jobs.advanceAt(extended.dueAt().plusSeconds(1));
		SellerRefundView again = refundOf(trade);
		assertThat(catchThrowableOfType(BusinessException.class,
				() -> refunds.extend(staff, trade.disputeId(), again.version(), "Lần hai"))
			.getCode()).isEqualTo(ErrorCodes.SELLER_REFUND_STATE_CONFLICT);
		SellerRefundView paid = refunds.complete(staff, trade.disputeId(), again.version(), "Có sao kê ngân hàng");

		assertThat(paid.completion()).isEqualTo(RefundCompletion.ADMIN_CONFIRMED);
		assertThat(auditRows("SELLER_REFUND_EXTENDED", extended.id())).isOne();
		assertThat(auditRows("SELLER_REFUND_COMPLETED", extended.id())).isOne();
		assertThat(refunds.pendingObligations(trade.seller())).isEmpty();
	}

	@Test
	@DisplayName("job: no buyer answer 72 h after SENT → COMPLETED (AUTO_CONFIRMED); \"Chưa nhận được\" escalates")
	void buyerSilenceAndComplaint() {
		Trade silent = disputed("COMPLETED");
		addAccount(silent.buyer());
		decide(silent, Set.of(DisputeAction.SELLER_REFUND), false);
		refunds.reportSent(silent.seller(), silent.disputeId(), SellerRefundMethod.CASH,
				List.of(readyImage(silent.seller())));

		jobs.advanceAt(seconds(refundOf(silent).sentAt()).plus(Duration.ofHours(72)).plusSeconds(1));

		assertThat(refundOf(silent).completion()).isEqualTo(RefundCompletion.AUTO_CONFIRMED);

		Trade complaint = disputed("COMPLETED");
		addAccount(complaint.buyer());
		decide(complaint, Set.of(DisputeAction.SELLER_REFUND), false);
		refunds.reportSent(complaint.seller(), complaint.disputeId(), SellerRefundMethod.BANK_TRANSFER,
				List.of(readyImage(complaint.seller())));
		SellerRefundView escalated = refunds.reportNotReceived(complaint.buyer(), complaint.disputeId(),
				"Chưa thấy tiền về");

		assertThat(escalated.escalationReason()).isEqualTo(EscalationReason.NOT_RECEIVED);
		SellerRefundView closed = refunds.close(staff, complaint.disputeId(), escalated.version(),
				"Không liên lạc được người bán");
		assertThat(closed.status()).isEqualTo(SellerRefundStatus.CLOSED);
		assertThat(auditRows("SELLER_REFUND_CLOSED", closed.id())).isOne();
	}

}

package vn.edu.uit.nearby.nearby_backend.chat.notification.application;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import vn.edu.uit.nearby.nearby_backend.chat.application.TradeContext;
import vn.edu.uit.nearby.nearby_backend.chat.notification.application.NotificationService.Request;
import vn.edu.uit.nearby.nearby_backend.chat.notification.domain.NotificationType;
import vn.edu.uit.nearby.nearby_backend.chat.notification.domain.SourceEventId;
import vn.edu.uit.nearby.nearby_backend.moderation.AppealDecided;
import vn.edu.uit.nearby.nearby_backend.moderation.DisputeOpened;
import vn.edu.uit.nearby.nearby_backend.moderation.DisputeResolved;
import vn.edu.uit.nearby.nearby_backend.moderation.DisputeWithdrawn;
import vn.edu.uit.nearby.nearby_backend.moderation.ReportDismissed;
import vn.edu.uit.nearby.nearby_backend.moderation.ReportUpheld;
import vn.edu.uit.nearby.nearby_backend.moderation.SanctionIssued;
import vn.edu.uit.nearby.nearby_backend.moderation.SellerRefundChanged;
import vn.edu.uit.nearby.nearby_backend.transaction.TransactionSnapshot;

/**
 * FR-NT-01 moderation notifications (register NT-W4; moderation plan R3, R7): the
 * reporter learns every decision, the warned user the warning, the appellant the appeal
 * result and both parties each step of a dispute. Nothing sent to a reported user names
 * the report or the reporter. Each is keyed by its event, so a replay creates nothing
 * (FR-NT-04).
 */
@Component
class ModerationNotifications {

	static final String UPHELD_OUTCOME = "đã xác nhận vi phạm và xử lý";

	static final String DISMISSED_OUTCOME = "không phát hiện vi phạm";

	static final String TARGET_GONE_OUTCOME = "nội dung đã không còn tồn tại";

	static final String LIFTED_OUTCOME = "xử phạt đã được gỡ bỏ";

	static final String KEPT_OUTCOME = "xử phạt được giữ nguyên";

	private static final String WARNING = "WARNING";

	private static final String SANCTION_LIFTED = "SANCTION_LIFTED";

	private static final String UPHELD = "UPHELD";

	private final NotificationService notifications;

	private final TradeContext context;

	ModerationNotifications(NotificationService notifications, TradeContext context) {
		this.notifications = notifications;
		this.context = context;
	}

	@ApplicationModuleListener
	void onReportUpheld(ReportUpheld e) {
		notify(e.reporterId(), NotificationType.REPORT_RESULT, null, Map.of("outcome", UPHELD_OUTCOME),
				SourceEventId.of("ReportUpheld", e.reportId()));
	}

	@ApplicationModuleListener
	void onReportDismissed(ReportDismissed e) {
		notify(e.reporterId(), NotificationType.REPORT_RESULT, null,
				Map.of("outcome", e.bySystem() ? TARGET_GONE_OUTCOME : DISMISSED_OUTCOME),
				SourceEventId.of("ReportDismissed", e.reportId()));
	}

	@ApplicationModuleListener
	void onSanctionIssued(SanctionIssued e) {
		if (WARNING.equals(e.type())) {
			notify(e.userId(), NotificationType.SANCTION_WARNING, null, Map.of("reason", e.reason()),
					SourceEventId.of("SanctionIssued", e.sanctionId()));
		}
	}

	@ApplicationModuleListener
	void onAppealDecided(AppealDecided e) {
		notify(e.userId(), NotificationType.APPEAL_RESULT, null,
				Map.of("outcome", SANCTION_LIFTED.equals(e.outcome()) ? LIFTED_OUTCOME : KEPT_OUTCOME),
				SourceEventId.of("AppealDecided", e.appealId()));
	}

	@ApplicationModuleListener
	void onDisputeOpened(DisputeOpened e) {
		notifyDispute(e.againstUserId(), e.disputeId(), e.transactionId(), "đã được mở, hãy bổ sung bằng chứng",
				"DisputeOpened", e.occurredAt());
	}

	@ApplicationModuleListener
	void onDisputeResolved(DisputeResolved e) {
		String outcome = UPHELD.equals(e.outcome()) ? "khiếu nại được chấp nhận" : "khiếu nại không được chấp nhận";
		notifyDispute(e.raisedBy(), e.disputeId(), e.transactionId(), outcome, "DisputeResolved", e.occurredAt());
		notifyDispute(e.againstUserId(), e.disputeId(), e.transactionId(), outcome, "DisputeResolved", e.occurredAt());
	}

	@ApplicationModuleListener
	void onDisputeWithdrawn(DisputeWithdrawn e) {
		notifyDispute(e.againstUserId(), e.disputeId(), e.transactionId(), "đã được rút", "DisputeWithdrawn",
				e.occurredAt());
	}

	/**
	 * SRS 1.2 {@code tab:events} {@code SellerRefundChanged}: who is told at each step of
	 * {@code tab:sm-seller-refund}; the notification opens the dispute (A35). Never the
	 * buyer's account.
	 */
	@ApplicationModuleListener
	void onSellerRefundChanged(SellerRefundChanged e) {
		String amount = TradeContext.price(e.amount());
		String due = e.dueAt() == null ? "" : TradeContext.time(e.dueAt());
		switch (e.stage()) {
			case REQUESTED -> {
				notifyRefund(e, e.sellerId(), "bạn cần hoàn " + amount + " cho người mua trước " + due);
				notifyRefund(e, e.buyerId(), "người bán cần hoàn " + amount + " cho bạn trước " + due);
			}
			case ACCOUNT_NEEDED -> {
				notifyRefund(e, e.sellerId(),
						"bạn cần hoàn " + amount + " cho người mua; người mua đang thêm tài khoản nhận tiền");
				notifyRefund(e, e.buyerId(), "hãy thêm tài khoản nhận tiền để nhận " + amount
						+ " tiền hoàn; người bán sẽ thấy số tài khoản này trong mã QR");
			}
			case ACCOUNT_ADDED ->
				notifyRefund(e, e.sellerId(), "người mua đã thêm tài khoản, hãy hoàn " + amount + " trước " + due);
			case SELLER_REMINDER ->
				notifyRefund(e, e.sellerId(), "sắp đến hạn hoàn " + amount + " cho người mua (" + due + ")");
			case SENT -> notifyRefund(e, e.buyerId(), "người bán báo đã hoàn " + amount + ", hãy kiểm tra và xác nhận");
			case BUYER_REMINDER ->
				notifyRefund(e, e.buyerId(), "hãy xác nhận bạn đã nhận " + amount + " tiền hoàn từ người bán");
			case COMPLETED -> notifyBoth(e, "việc hoàn " + amount + " đã hoàn tất");
			case ESCALATED -> notifyBoth(e, "việc hoàn tiền đã được chuyển cho Nearby xử lý");
			case EXTENDED -> notifyBoth(e, "Nearby đã gia hạn việc hoàn tiền tới " + due);
			case CLOSED -> notifyBoth(e, "yêu cầu hoàn tiền đã được đóng");
		}
	}

	private void notifyBoth(SellerRefundChanged e, String outcome) {
		notifyRefund(e, e.sellerId(), outcome);
		notifyRefund(e, e.buyerId(), outcome);
	}

	private void notifyRefund(SellerRefundChanged e, UUID recipient, String outcome) {
		notifyDispute(recipient, e.disputeId(), e.transactionId(), outcome, "SellerRefundChanged." + e.stage().name(),
				e.occurredAt());
	}

	private void notifyDispute(UUID recipient, UUID disputeId, UUID transactionId, String outcome, String event,
			Instant at) {
		String listing = context.transaction(transactionId)
			.map(TransactionSnapshot::listingId)
			.map(context::listingTitle)
			.orElse("giao dịch");
		notify(recipient, NotificationType.DISPUTE_UPDATE, disputeId.toString(),
				Map.of("listing", listing, "outcome", outcome), SourceEventId.of(event, disputeId, recipient, at));
	}

	private void notify(UUID recipient, NotificationType type, @Nullable String targetId, Map<String, String> arguments,
			UUID sourceEventId) {
		notifications.notify(new Request(recipient, type, targetId, new HashMap<>(arguments), sourceEventId));
	}

}

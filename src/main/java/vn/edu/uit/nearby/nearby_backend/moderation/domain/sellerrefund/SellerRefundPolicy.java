package vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund;

import java.time.Duration;

/**
 * The {@code seller_refund.*} keys of {@code tab:params} (SRS 1.2).
 *
 * @param payWindow {@code seller_refund.pay_days}
 * @param accountWait {@code seller_refund.account_wait_days}
 * @param sellerReminderBefore {@code seller_refund.seller_reminder_hours} before the
 * deadline
 * @param buyerReminderAfter {@code seller_refund.buyer_reminder_hours} after SENT
 * @param autoConfirmAfter {@code seller_refund.auto_confirm_hours} after SENT
 */
public record SellerRefundPolicy(Duration payWindow, Duration accountWait, Duration sellerReminderBefore,
		Duration buyerReminderAfter, Duration autoConfirmAfter) {

}

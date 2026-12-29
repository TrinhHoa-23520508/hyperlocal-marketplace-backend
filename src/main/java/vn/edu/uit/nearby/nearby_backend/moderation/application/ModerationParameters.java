package vn.edu.uit.nearby.nearby_backend.moderation.application;

import java.time.Duration;

import org.springframework.stereotype.Component;

import vn.edu.uit.nearby.nearby_backend.identity.AppParameters;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.report.ReportQuota;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sanction.AppealRules;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundPolicy;
import vn.edu.uit.nearby.nearby_backend.shared.storage.ImageUploadPolicy;

/**
 * Typed access to the moderation keys of {@code tab:params} (seeded by V19 and V20). Read
 * on every call so a changed value applies without a restart.
 */
@Component
public class ModerationParameters {

	private static final String REPORT_MAX_PER_DAY = "report.max_per_day";

	private static final String REPORT_DUPLICATE_WINDOW_HOURS = "report.duplicate_window_hours";

	private static final String APPEAL_WINDOW_DAYS = "appeal.window_days";

	private static final String DISPUTE_WINDOW_DAYS = "dispute.window_days";

	private static final String IMAGE_MAX_BYTES = "image.max_bytes";

	private static final String ORPHAN_TTL_HOURS = "upload.orphan_ttl_hours";

	private static final String SELLER_REFUND_PAY_DAYS = "seller_refund.pay_days";

	private static final String SELLER_REFUND_ACCOUNT_WAIT_DAYS = "seller_refund.account_wait_days";

	private static final String SELLER_REFUND_SELLER_REMINDER_HOURS = "seller_refund.seller_reminder_hours";

	private static final String SELLER_REFUND_BUYER_REMINDER_HOURS = "seller_refund.buyer_reminder_hours";

	private static final String SELLER_REFUND_AUTO_CONFIRM_HOURS = "seller_refund.auto_confirm_hours";

	private final AppParameters parameters;

	ModerationParameters(AppParameters parameters) {
		this.parameters = parameters;
	}

	public ReportQuota reportQuota() {
		return new ReportQuota(parameters.getInt(REPORT_MAX_PER_DAY),
				Duration.ofHours(parameters.getInt(REPORT_DUPLICATE_WINDOW_HOURS)));
	}

	public AppealRules appealRules() {
		return new AppealRules(Duration.ofDays(parameters.getInt(APPEAL_WINDOW_DAYS)));
	}

	public Duration disputeWindow() {
		return Duration.ofDays(parameters.getInt(DISPUTE_WINDOW_DAYS));
	}

	/**
	 * SRS 1.2 {@code tab:params}, the {@code seller_refund.*} keys (FR-MD-07).
	 */
	public SellerRefundPolicy sellerRefundPolicy() {
		return new SellerRefundPolicy(Duration.ofDays(parameters.getInt(SELLER_REFUND_PAY_DAYS)),
				Duration.ofDays(parameters.getInt(SELLER_REFUND_ACCOUNT_WAIT_DAYS)),
				Duration.ofHours(parameters.getInt(SELLER_REFUND_SELLER_REMINDER_HOURS)),
				Duration.ofHours(parameters.getInt(SELLER_REFUND_BUYER_REMINDER_HOURS)),
				Duration.ofHours(parameters.getInt(SELLER_REFUND_AUTO_CONFIRM_HOURS)));
	}

	public ImageUploadPolicy imageUploadPolicy() {
		return new ImageUploadPolicy(parameters.getInt(IMAGE_MAX_BYTES));
	}

	/**
	 * How long an evidence photo may stay unused before the hourly cleanup removes it.
	 */
	public Duration orphanImageTtl() {
		return Duration.ofHours(parameters.getInt(ORPHAN_TTL_HOURS));
	}

}

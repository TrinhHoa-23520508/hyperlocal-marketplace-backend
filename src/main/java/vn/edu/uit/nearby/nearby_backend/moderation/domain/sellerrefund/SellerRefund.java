package vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.DecisionReason;
import vn.edu.uit.nearby.nearby_backend.shared.constant.ErrorCodes;
import vn.edu.uit.nearby.nearby_backend.shared.error.ConflictException;
import vn.edu.uit.nearby.nearby_backend.shared.error.InvalidRequestException;
import vn.edu.uit.nearby.nearby_backend.shared.error.OperationNotAllowedException;

/**
 * A seller's direct refund to the buyer after a dispute upheld with SELLER_REFUND
 * (FR-MD-07, UC-AD-06 A5-A7). Every move follows SRS table {@code tab:sm-seller-refund}.
 * The platform never holds or moves this money; it only records who owes what and by
 * when, and what each side said.
 */
@Getter
@Entity
@Table(name = "seller_refunds")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SellerRefund {

	public static final int MIN_PROOF_IMAGES = 1;

	public static final int MAX_PROOF_IMAGES = 3;

	public static final int MAX_BUYER_NOTE_LENGTH = 500;

	private static final String MEMO_PREFIX = "HT-";

	private static final int MEMO_CODE_LENGTH = 8;

	@Id
	private UUID id;

	@Column(name = "dispute_id", nullable = false, updatable = false)
	private UUID disputeId;

	@Column(name = "transaction_id", nullable = false, updatable = false)
	private UUID transactionId;

	@Column(name = "payment_id", updatable = false)
	private @Nullable UUID paymentId;

	@Column(name = "seller_id", nullable = false, updatable = false)
	private UUID sellerId;

	@Column(name = "buyer_id", nullable = false, updatable = false)
	private UUID buyerId;

	@Column(nullable = false, updatable = false)
	private long amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private SellerRefundStatus status;

	@Column(name = "due_at")
	private @Nullable Instant dueAt;

	@Column(name = "account_deadline_at")
	private @Nullable Instant accountDeadlineAt;

	@Enumerated(EnumType.STRING)
	private @Nullable SellerRefundMethod method;

	@Getter(AccessLevel.NONE)
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "proof_keys")
	private String @Nullable [] proofKeys;

	@Column(name = "buyer_note")
	private @Nullable String buyerNote;

	@Enumerated(EnumType.STRING)
	@Column(name = "escalation_reason")
	private @Nullable EscalationReason escalationReason;

	@Enumerated(EnumType.STRING)
	private @Nullable RefundCompletion completion;

	@Enumerated(EnumType.STRING)
	@Column(name = "close_reason")
	private @Nullable RefundCloseReason closeReason;

	@Column(name = "handled_by")
	private @Nullable UUID handledBy;

	@Column(name = "sent_at")
	private @Nullable Instant sentAt;

	@Column(name = "escalated_at")
	private @Nullable Instant escalatedAt;

	@Column(name = "extended_at")
	private @Nullable Instant extendedAt;

	@Column(name = "completed_at")
	private @Nullable Instant completedAt;

	@Column(name = "closed_at")
	private @Nullable Instant closedAt;

	@Column(name = "seller_reminded_at")
	private @Nullable Instant sellerRemindedAt;

	@Column(name = "buyer_reminded_at")
	private @Nullable Instant buyerRemindedAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private long version;

	/**
	 * The decision row of {@code tab:sm-seller-refund}: REQUESTED when the buyer already
	 * has a payout account, otherwise WAITING_ACCOUNT.
	 */
	public static SellerRefund request(SellerRefundTerms terms, boolean buyerHasAccount, SellerRefundPolicy policy,
			Instant now) {
		SellerRefund refund = new SellerRefund();
		Instant at = truncated(now);
		refund.id = UUID.randomUUID();
		refund.disputeId = terms.disputeId();
		refund.transactionId = terms.transactionId();
		refund.paymentId = terms.paymentId();
		refund.sellerId = terms.sellerId();
		refund.buyerId = terms.buyerId();
		refund.amount = terms.amount();
		refund.createdAt = at;
		refund.updatedAt = at;
		if (buyerHasAccount) {
			refund.status = SellerRefundStatus.REQUESTED;
			refund.dueAt = at.plus(policy.payWindow());
		}
		else {
			refund.status = SellerRefundStatus.WAITING_ACCOUNT;
			refund.accountDeadlineAt = at.plus(policy.accountWait());
		}
		return refund;
	}

	public boolean isSeller(UUID userId) {
		return sellerId.equals(userId);
	}

	public boolean isBuyer(UUID userId) {
		return buyerId.equals(userId);
	}

	public List<String> proofKeys() {
		return proofKeys == null ? List.of() : List.of(proofKeys);
	}

	/**
	 * The memo of the VietQR to the buyer, {@code HT-<code>}.
	 */
	public String transferMemo() {
		return MEMO_PREFIX + id.toString().replace("-", "").substring(0, MEMO_CODE_LENGTH).toUpperCase(Locale.ROOT);
	}

	/**
	 * WAITING_ACCOUNT → REQUESTED: the deadline starts when the buyer has an account.
	 * @return false when the refund was not waiting for an account
	 */
	public boolean accountAdded(SellerRefundPolicy policy, Instant now) {
		if (status != SellerRefundStatus.WAITING_ACCOUNT) {
			return false;
		}
		moveTo(SellerRefundStatus.REQUESTED, now);
		dueAt = updatedAt.plus(policy.payWindow());
		return true;
	}

	/**
	 * "Tôi đã hoàn tiền": REQUESTED or ESCALATED → SENT; while WAITING_ACCOUNT only cash
	 * can be handed over.
	 * @throws OperationNotAllowedException 403 {@code ACCESS_DENIED} unless the seller
	 * @throws InvalidRequestException 400 {@code VALIDATION_FAILED} without 1–3 photos
	 * @throws ConflictException 409 {@code SELLER_REFUND_STATE_CONFLICT}
	 */
	public void reportSent(UUID userId, SellerRefundMethod sentWith, List<String> keys, Instant now) {
		requireRole(isSeller(userId), "Only the seller reports the refund.");
		if (keys.size() < MIN_PROOF_IMAGES || keys.size() > MAX_PROOF_IMAGES) {
			throw InvalidRequestException.invalidField("imageIds",
					"attach " + MIN_PROOF_IMAGES + " to " + MAX_PROOF_IMAGES + " photos of the transfer or receipt");
		}
		if (status == SellerRefundStatus.WAITING_ACCOUNT && sentWith != SellerRefundMethod.CASH) {
			throw stateConflict("The buyer has no payout account yet; only cash can be handed over.");
		}
		moveTo(SellerRefundStatus.SENT, now);
		method = sentWith;
		proofKeys = keys.toArray(String[]::new);
		sentAt = updatedAt;
		buyerRemindedAt = null;
	}

	/**
	 * "Đã nhận tiền": SENT → COMPLETED.
	 */
	public void confirmReceived(UUID userId, Instant now) {
		requireRole(isBuyer(userId), "Only the buyer confirms the refund.");
		requireStatus(SellerRefundStatus.SENT);
		complete(RefundCompletion.BUYER_CONFIRMED, null, now);
	}

	/**
	 * "Chưa nhận được": SENT → ESCALATED with the buyer's note.
	 * @throws vn.edu.uit.nearby.nearby_backend.shared.error.UnprocessableRequestException
	 * 422 {@code REASON_REQUIRED} without a note
	 */
	public void reportNotReceived(UUID userId, @Nullable String note, Instant now) {
		requireRole(isBuyer(userId), "Only the buyer says the refund did not arrive.");
		requireStatus(SellerRefundStatus.SENT);
		String text = DecisionReason.of(note, MAX_BUYER_NOTE_LENGTH).text();
		escalate(EscalationReason.NOT_RECEIVED, now);
		buyerNote = text;
	}

	/**
	 * Job: REQUESTED past its deadline → ESCALATED (OVERDUE).
	 */
	public boolean escalateIfOverdue(Instant now) {
		if (status != SellerRefundStatus.REQUESTED || now.isBefore(Objects.requireNonNull(dueAt))) {
			return false;
		}
		escalate(EscalationReason.OVERDUE, now);
		return true;
	}

	/**
	 * Job: SENT without an answer for {@code seller_refund.auto_confirm_hours} →
	 * COMPLETED.
	 */
	public boolean autoConfirmIfDue(SellerRefundPolicy policy, Instant now) {
		if (status != SellerRefundStatus.SENT
				|| now.isBefore(Objects.requireNonNull(sentAt).plus(policy.autoConfirmAfter()))) {
			return false;
		}
		complete(RefundCompletion.AUTO_CONFIRMED, null, now);
		return true;
	}

	/**
	 * Job: WAITING_ACCOUNT past {@code seller_refund.account_wait_days} → CLOSED.
	 */
	public boolean closeIfNoAccount(Instant now) {
		if (status != SellerRefundStatus.WAITING_ACCOUNT || now.isBefore(Objects.requireNonNull(accountDeadlineAt))) {
			return false;
		}
		close(RefundCloseReason.NO_ACCOUNT, null, now);
		return true;
	}

	/**
	 * Job: one reminder to the seller {@code seller_refund.seller_reminder_hours} before
	 * the deadline.
	 */
	public boolean remindSellerIfDue(SellerRefundPolicy policy, Instant now) {
		if (status != SellerRefundStatus.REQUESTED || sellerRemindedAt != null
				|| now.isBefore(Objects.requireNonNull(dueAt).minus(policy.sellerReminderBefore()))) {
			return false;
		}
		sellerRemindedAt = truncated(now);
		updatedAt = sellerRemindedAt;
		return true;
	}

	/**
	 * Job: one reminder to the buyer {@code seller_refund.buyer_reminder_hours} after
	 * SENT.
	 */
	public boolean remindBuyerIfDue(SellerRefundPolicy policy, Instant now) {
		if (status != SellerRefundStatus.SENT || buyerRemindedAt != null
				|| now.isBefore(Objects.requireNonNull(sentAt).plus(policy.buyerReminderAfter()))) {
			return false;
		}
		buyerRemindedAt = truncated(now);
		updatedAt = buyerRemindedAt;
		return true;
	}

	/**
	 * Admin: ESCALATED → REQUESTED with a new deadline, once.
	 */
	public void extend(UUID staffId, SellerRefundPolicy policy, Instant now) {
		requireStatus(SellerRefundStatus.ESCALATED);
		if (extendedAt != null) {
			throw stateConflict("The deadline was already extended once.");
		}
		moveTo(SellerRefundStatus.REQUESTED, now);
		extendedAt = updatedAt;
		dueAt = updatedAt.plus(policy.payWindow());
		sellerRemindedAt = null;
		handledBy = staffId;
	}

	/**
	 * Admin: ESCALATED → COMPLETED, the admin checked that the money arrived.
	 */
	public void completeByAdmin(UUID staffId, Instant now) {
		requireStatus(SellerRefundStatus.ESCALATED);
		complete(RefundCompletion.ADMIN_CONFIRMED, staffId, now);
	}

	/**
	 * Admin: ESCALATED → CLOSED, the money cannot be collected.
	 */
	public void closeByAdmin(UUID staffId, Instant now) {
		requireStatus(SellerRefundStatus.ESCALATED);
		close(RefundCloseReason.UNCOLLECTABLE, staffId, now);
	}

	private void escalate(EscalationReason reason, Instant now) {
		moveTo(SellerRefundStatus.ESCALATED, now);
		escalationReason = reason;
		escalatedAt = updatedAt;
	}

	private void complete(RefundCompletion how, @Nullable UUID staffId, Instant now) {
		moveTo(SellerRefundStatus.COMPLETED, now);
		completion = how;
		completedAt = updatedAt;
		if (staffId != null) {
			handledBy = staffId;
		}
	}

	private void close(RefundCloseReason reason, @Nullable UUID staffId, Instant now) {
		moveTo(SellerRefundStatus.CLOSED, now);
		closeReason = reason;
		closedAt = updatedAt;
		if (staffId != null) {
			handledBy = staffId;
		}
	}

	private void requireStatus(SellerRefundStatus expected) {
		if (status != expected) {
			throw stateConflict("The refund is " + status.name() + ".");
		}
	}

	private void moveTo(SellerRefundStatus target, Instant now) {
		if (!status.canMoveTo(target)) {
			throw stateConflict("The refund is " + status.name() + ".");
		}
		status = target;
		updatedAt = truncated(now);
	}

	private ConflictException stateConflict(String message) {
		return new ConflictException(ErrorCodes.SELLER_REFUND_STATE_CONFLICT, message, Map.of("status", status.name()));
	}

	private static void requireRole(boolean allowed, String message) {
		if (!allowed) {
			throw new OperationNotAllowedException(ErrorCodes.ACCESS_DENIED, message);
		}
	}

	private static Instant truncated(Instant instant) {
		return instant.truncatedTo(ChronoUnit.MILLIS);
	}

}

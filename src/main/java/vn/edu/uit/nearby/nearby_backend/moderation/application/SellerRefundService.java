package vn.edu.uit.nearby.nearby_backend.moderation.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.swagger.v3.oas.annotations.media.Schema;
import vn.edu.uit.nearby.nearby_backend.identity.AccountDeletionBlocker;
import vn.edu.uit.nearby.nearby_backend.identity.AdminAudit;
import vn.edu.uit.nearby.nearby_backend.identity.AuditRecord;
import vn.edu.uit.nearby.nearby_backend.moderation.SellerRefundChanged;
import vn.edu.uit.nearby.nearby_backend.moderation.SellerRefundChanged.Stage;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.DecisionReason;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.EscalationReason;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.RefundCloseReason;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.RefundCompletion;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefund;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundMethod;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundPolicy;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundStatus;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundTerms;
import vn.edu.uit.nearby.nearby_backend.moderation.infrastructure.SellerRefundRepository;
import vn.edu.uit.nearby.nearby_backend.payment.RefundTransfers;
import vn.edu.uit.nearby.nearby_backend.payment.RefundTransfers.TransferQr;
import vn.edu.uit.nearby.nearby_backend.shared.constant.ErrorCodes;
import vn.edu.uit.nearby.nearby_backend.shared.error.ConflictException;
import vn.edu.uit.nearby.nearby_backend.shared.error.OperationNotAllowedException;
import vn.edu.uit.nearby.nearby_backend.shared.error.ResourceNotFoundException;

/**
 * SRS 1.2 FR-MD-07, UC-AD-06 A5-A7 and {@code tab:sm-seller-refund}: the seller refunds
 * the buyer directly after a dispute upheld with SELLER_REFUND; the buyer confirms or
 * says it did not arrive; the 5-minute job handles deadlines, reminders and the
 * auto-confirmation; staff with {@code DISPUTES_DECIDE} settle an ESCALATED refund. Each
 * move publishes {@link SellerRefundChanged}. The buyer's account number only ever
 * appears inside the QR string sent to the seller, never in a log, an audit row or a
 * notification.
 */
@Service
@Transactional
public class SellerRefundService implements AccountDeletionBlocker {

	/**
	 * {@code ACCOUNT_DELETION_BLOCKED} blocker code (FR-ID-16).
	 */
	static final String SELLER_REFUND_PENDING = "SELLER_REFUND_PENDING";

	static final String SELLER_REFUND_TARGET = "SELLER_REFUND";

	private static final String STATUS = "status";

	private final SellerRefundRepository refunds;

	private final RefundTransfers transfers;

	private final EvidenceImageService evidenceImages;

	private final ModerationParameters parameters;

	private final AdminAudit audit;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	SellerRefundService(SellerRefundRepository refunds, RefundTransfers transfers, EvidenceImageService evidenceImages,
			ModerationParameters parameters, AdminAudit audit, ApplicationEventPublisher events, Clock clock) {
		this.refunds = refunds;
		this.transfers = transfers;
		this.evidenceImages = evidenceImages;
		this.parameters = parameters;
		this.audit = audit;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * What both parties and W07 see. The Nearby note is the dispute's resolution note.
	 *
	 * @param proofUrls short-lived links to the seller's photos
	 * @param extensionUsed the one extension was already granted
	 * @param transferMemo the memo of the VietQR to the buyer, {@code HT-<code>}
	 */
	@Schema(name = "SellerRefund")
	public record SellerRefundView(UUID id, UUID disputeId, SellerRefundStatus status, long amount, UUID sellerId,
			UUID buyerId, @Nullable Instant dueAt, @Nullable Instant accountDeadlineAt,
			@Nullable SellerRefundMethod method, List<String> proofUrls, @Nullable String buyerNote,
			@Nullable EscalationReason escalationReason, @Nullable RefundCompletion completion,
			@Nullable RefundCloseReason closeReason, boolean extensionUsed, String transferMemo,
			@Nullable Instant sentAt, @Nullable Instant escalatedAt, @Nullable Instant completedAt,
			@Nullable Instant closedAt, Instant createdAt, long version) {

	}

	// ---- reads ----

	@Transactional(readOnly = true)
	public Optional<SellerRefundView> ofDispute(UUID disputeId) {
		return refunds.findByDisputeId(disputeId).map(this::viewOf);
	}

	/**
	 * W07 rows: the refund state of each dispute that has one, in one query.
	 */
	@Transactional(readOnly = true)
	public Map<UUID, SellerRefundStatus> statusesOf(Collection<UUID> disputeIds) {
		if (disputeIds.isEmpty()) {
			return Map.of();
		}
		return refunds.findByDisputeIdIn(disputeIds)
			.stream()
			.collect(Collectors.toMap(SellerRefund::getDisputeId, SellerRefund::getStatus));
	}

	/**
	 * FR-ID-16: the seller cannot delete the account while a refund is still owed.
	 */
	@Override
	@Transactional(readOnly = true)
	public List<String> pendingObligations(UUID userId) {
		return refunds.existsBySellerIdAndStatusIn(userId, SellerRefundStatus.openStatuses())
				? List.of(SELLER_REFUND_PENDING) : List.of();
	}

	// ---- decision (UC-AD-06 A5) ----

	/**
	 * Called inside the deciding transaction of a SELLER_REFUND decision.
	 */
	SellerRefund open(SellerRefundTerms terms, Instant now) {
		SellerRefund refund = refunds.saveAndFlush(SellerRefund.request(terms,
				transfers.hasPayoutAccount(terms.buyerId()), parameters.sellerRefundPolicy(), now));
		publish(refund, refund.getStatus() == SellerRefundStatus.REQUESTED ? Stage.REQUESTED : Stage.ACCOUNT_NEEDED,
				now);
		return refund;
	}

	// ---- parties (A35, A22) ----

	/**
	 * The seller's VietQR to the buyer's payout account for the whole amount.
	 * @throws ConflictException 409 {@code SELLER_REFUND_STATE_CONFLICT} unless REQUESTED
	 * or ESCALATED, or when the buyer has no payout account
	 */
	@Transactional(readOnly = true)
	public TransferQr qr(UUID userId, UUID disputeId) {
		SellerRefund refund = partyRefund(userId, disputeId, false);
		if (!refund.isSeller(userId)) {
			throw new OperationNotAllowedException(ErrorCodes.ACCESS_DENIED, "Only the seller pays the refund.");
		}
		if (refund.getStatus() != SellerRefundStatus.REQUESTED && refund.getStatus() != SellerRefundStatus.ESCALATED) {
			throw stateConflict(refund, "No transfer is due: the refund is " + refund.getStatus().name() + ".");
		}
		return transfers.transferQrTo(refund.getBuyerId(), refund.getAmount(), refund.transferMemo())
			.orElseThrow(() -> stateConflict(refund, "The buyer has no payout account; hand over cash instead."));
	}

	/**
	 * "Tôi đã hoàn tiền" with 1–3 photos of the transfer or the cash receipt.
	 */
	public SellerRefundView reportSent(UUID userId, UUID disputeId, SellerRefundMethod method, List<UUID> imageIds) {
		SellerRefund refund = partyRefund(userId, disputeId, true);
		List<String> keys = evidenceImages.usableKeys(userId, imageIds, SellerRefund.MAX_PROOF_IMAGES, "imageIds");
		Instant now = clock.instant();
		refund.reportSent(userId, method, keys, now);
		evidenceImages.markAttached(imageIds, EvidenceImageService.DISPUTE, disputeId);
		return changed(refund, Stage.SENT, now);
	}

	/**
	 * "Đã nhận tiền".
	 */
	public SellerRefundView confirm(UUID userId, UUID disputeId) {
		SellerRefund refund = partyRefund(userId, disputeId, true);
		Instant now = clock.instant();
		refund.confirmReceived(userId, now);
		markPayment(refund, now);
		return changed(refund, Stage.COMPLETED, now);
	}

	/**
	 * "Chưa nhận được" with a note: the admin takes over.
	 */
	public SellerRefundView reportNotReceived(UUID userId, UUID disputeId, @Nullable String note) {
		SellerRefund refund = partyRefund(userId, disputeId, true);
		Instant now = clock.instant();
		refund.reportNotReceived(userId, note, now);
		return changed(refund, Stage.ESCALATED, now);
	}

	// ---- staff (W07, UC-AD-06 A7) ----

	public SellerRefundView extend(UUID staffId, UUID disputeId, long version, @Nullable String note) {
		SellerRefund refund = staffRefund(disputeId, version);
		String reason = DecisionReason.of(note, SellerRefund.MAX_BUYER_NOTE_LENGTH).text();
		Instant now = clock.instant();
		refund.extend(staffId, parameters.sellerRefundPolicy(), now);
		audited(refund, staffId, ModerationAuditAction.SELLER_REFUND_EXTENDED, reason);
		return changed(refund, Stage.EXTENDED, now);
	}

	public SellerRefundView complete(UUID staffId, UUID disputeId, long version, @Nullable String note) {
		SellerRefund refund = staffRefund(disputeId, version);
		String reason = DecisionReason.of(note, SellerRefund.MAX_BUYER_NOTE_LENGTH).text();
		Instant now = clock.instant();
		refund.completeByAdmin(staffId, now);
		markPayment(refund, now);
		audited(refund, staffId, ModerationAuditAction.SELLER_REFUND_COMPLETED, reason);
		return changed(refund, Stage.COMPLETED, now);
	}

	public SellerRefundView close(UUID staffId, UUID disputeId, long version, @Nullable String note) {
		SellerRefund refund = staffRefund(disputeId, version);
		String reason = DecisionReason.of(note, SellerRefund.MAX_BUYER_NOTE_LENGTH).text();
		Instant now = clock.instant();
		refund.closeByAdmin(staffId, now);
		audited(refund, staffId, ModerationAuditAction.SELLER_REFUND_CLOSED, reason);
		return changed(refund, Stage.CLOSED, now);
	}

	// ---- system ----

	/**
	 * {@code PayoutAccountSaved}: the buyer's waiting refunds become REQUESTED.
	 * @return how many moved
	 */
	public int accountSaved(UUID buyerId) {
		int moved = 0;
		Instant now = clock.instant();
		SellerRefundPolicy policy = parameters.sellerRefundPolicy();
		for (UUID refundId : refunds.findWaitingIdsOfBuyer(buyerId)) {
			SellerRefund refund = refunds.findLockedById(refundId).orElseThrow();
			if (refund.accountAdded(policy, now)) {
				changed(refund, Stage.ACCOUNT_ADDED, now);
				moved++;
			}
		}
		return moved;
	}

	/**
	 * One step of the 5-minute job for one refund, under its row lock; running it twice
	 * changes nothing more (each reminder is sent once).
	 * @return whether the refund moved or a reminder went out
	 */
	public boolean advance(UUID refundId, Instant now) {
		Optional<SellerRefund> locked = refunds.findLockedById(refundId);
		if (locked.isEmpty()) {
			return false;
		}
		SellerRefund refund = locked.get();
		SellerRefundPolicy policy = parameters.sellerRefundPolicy();
		Optional<Stage> stage = stepOf(refund, policy, now);
		stage.ifPresent(found -> {
			if (found == Stage.COMPLETED) {
				markPayment(refund, now);
			}
			changed(refund, found, now);
		});
		return stage.isPresent();
	}

	private static Optional<Stage> stepOf(SellerRefund refund, SellerRefundPolicy policy, Instant now) {
		if (refund.closeIfNoAccount(now)) {
			return Optional.of(Stage.CLOSED);
		}
		if (refund.escalateIfOverdue(now)) {
			return Optional.of(Stage.ESCALATED);
		}
		if (refund.autoConfirmIfDue(policy, now)) {
			return Optional.of(Stage.COMPLETED);
		}
		if (refund.remindSellerIfDue(policy, now)) {
			return Optional.of(Stage.SELLER_REMINDER);
		}
		if (refund.remindBuyerIfDue(policy, now)) {
			return Optional.of(Stage.BUYER_REMINDER);
		}
		return Optional.empty();
	}

	// ---- helpers ----

	private SellerRefund partyRefund(UUID userId, UUID disputeId, boolean lock) {
		Optional<SellerRefund> found = lock ? refunds.findLockedByDisputeId(disputeId)
				: refunds.findByDisputeId(disputeId);
		return found.filter(refund -> refund.isSeller(userId) || refund.isBuyer(userId))
			.orElseThrow(SellerRefundService::notFound);
	}

	private SellerRefund staffRefund(UUID disputeId, long version) {
		SellerRefund refund = refunds.findLockedByDisputeId(disputeId).orElseThrow(SellerRefundService::notFound);
		if (refund.getVersion() != version) {
			throw new ConflictException(ErrorCodes.VERSION_CONFLICT,
					"The refund was changed by another request; reload and retry.",
					Map.of("currentVersion", refund.getVersion()));
		}
		return refund;
	}

	private void markPayment(SellerRefund refund, Instant now) {
		UUID paymentId = refund.getPaymentId();
		if (paymentId != null) {
			transfers.markSellerRefunded(paymentId, now);
		}
	}

	private void audited(SellerRefund refund, UUID staffId, ModerationAuditAction action, String reason) {
		audit.record(AuditRecord.of(staffId, action.name(), SELLER_REFUND_TARGET, refund.getId())
			.withAfter(Map.of(STATUS, refund.getStatus().name(), "disputeId", refund.getDisputeId().toString()))
			.withReason(reason));
	}

	private SellerRefundView changed(SellerRefund refund, Stage stage, Instant now) {
		SellerRefund saved = refunds.saveAndFlush(refund);
		publish(saved, stage, now);
		return viewOf(saved);
	}

	private void publish(SellerRefund refund, Stage stage, Instant now) {
		events.publishEvent(new SellerRefundChanged(refund.getId(), refund.getDisputeId(), refund.getTransactionId(),
				refund.getSellerId(), refund.getBuyerId(), refund.getAmount(), refund.getStatus().name(), stage,
				refund.getDueAt(), now));
	}

	private SellerRefundView viewOf(SellerRefund refund) {
		return new SellerRefundView(refund.getId(), refund.getDisputeId(), refund.getStatus(), refund.getAmount(),
				refund.getSellerId(), refund.getBuyerId(), refund.getDueAt(), refund.getAccountDeadlineAt(),
				refund.getMethod(), refund.proofKeys().stream().map(evidenceImages::linkOf).toList(),
				refund.getBuyerNote(), refund.getEscalationReason(), refund.getCompletion(), refund.getCloseReason(),
				refund.getExtendedAt() != null, refund.transferMemo(), refund.getSentAt(), refund.getEscalatedAt(),
				refund.getCompletedAt(), refund.getClosedAt(), refund.getCreatedAt(), refund.getVersion());
	}

	private static ConflictException stateConflict(SellerRefund refund, String message) {
		return new ConflictException(ErrorCodes.SELLER_REFUND_STATE_CONFLICT, message,
				Map.of(STATUS, refund.getStatus().name()));
	}

	private static ResourceNotFoundException notFound() {
		return new ResourceNotFoundException(ErrorCodes.SELLER_REFUND_NOT_FOUND, "Seller refund not found.");
	}

}

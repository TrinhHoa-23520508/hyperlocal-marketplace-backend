package vn.edu.uit.nearby.nearby_backend.moderation.web;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import vn.edu.uit.nearby.nearby_backend.moderation.TradeTranscripts.TranscriptLine;
import vn.edu.uit.nearby.nearby_backend.moderation.application.DisputeService;
import vn.edu.uit.nearby.nearby_backend.moderation.application.DisputeService.AdminDisputeView;
import vn.edu.uit.nearby.nearby_backend.moderation.application.DisputeService.Decision;
import vn.edu.uit.nearby.nearby_backend.moderation.application.DisputeService.QueueFilter;
import vn.edu.uit.nearby.nearby_backend.moderation.application.SellerRefundService;
import vn.edu.uit.nearby.nearby_backend.moderation.application.SellerRefundService.SellerRefundView;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute.DisputeStatus;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.dispute.DisputeType;
import vn.edu.uit.nearby.nearby_backend.moderation.web.ModerationRequests.AddEvidence;
import vn.edu.uit.nearby.nearby_backend.moderation.web.ModerationRequests.DisputeResolution;
import vn.edu.uit.nearby.nearby_backend.moderation.web.ModerationRequests.RejectProposal;
import vn.edu.uit.nearby.nearby_backend.moderation.web.ModerationRequests.SellerRefundStaffAction;
import vn.edu.uit.nearby.nearby_backend.moderation.web.ModerationRequests.VersionOnly;
import vn.edu.uit.nearby.nearby_backend.shared.constant.ApiPaths;
import vn.edu.uit.nearby.nearby_backend.shared.security.AdminPermissions;
import vn.edu.uit.nearby.nearby_backend.shared.security.CurrentUser;
import vn.edu.uit.nearby.nearby_backend.shared.web.CursorPage;

/**
 * W07 disputes (FR-MD-04, FR-MD-07, UC-AD-06). A decision with REFUND or RELEASE is a
 * proposal that Finance approves or rejects (two-person rule, plan D7).
 */
@Tag(name = "Admin: disputes",
		description = "Dispute queue, evidence, resolution and Finance approval (FR-MD-04/07, UC-AD-06; W07)")
@RestController
@RequestMapping(ApiPaths.ADMIN_DISPUTES)
public class AdminDisputeController {

	private final DisputeService disputes;

	private final SellerRefundService sellerRefunds;

	public AdminDisputeController(DisputeService disputes, SellerRefundService sellerRefunds) {
		this.disputes = disputes;
		this.sellerRefunds = sellerRefunds;
	}

	@Operation(operationId = "adminListDisputes",
			summary = "W07 queue: PAYMENT disputes with held money first, then oldest; awaitingApproval=true is the "
					+ "Finance queue")
	@PreAuthorize(AdminPermissions.DISPUTES_READ)
	@GetMapping
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "400", description = "INVALID_CURSOR")
	public CursorPage<AdminDisputeView> list(@RequestParam(required = false) @Nullable DisputeStatus status,
			@RequestParam(required = false) @Nullable DisputeType type,
			@RequestParam(required = false) @Nullable Boolean awaitingApproval,
			@Parameter(
					description = "true: \"Cần xử lý hoàn tiền\", a seller refund is ESCALATED (SRS 1.2)") @RequestParam(
							required = false) @Nullable Boolean sellerRefundAttention,
			@RequestParam(required = false) @Nullable String cursor,
			@RequestParam(required = false) @Nullable Integer limit) {
		return disputes.page(new QueueFilter(status, type, awaitingApproval, sellerRefundAttention), cursor, limit);
	}

	@Operation(operationId = "adminGetDispute",
			summary = "W07 detail: both parties' evidence, the trade, the payment and any waiting proposal")
	@PreAuthorize(AdminPermissions.DISPUTES_READ)
	@GetMapping("/{disputeId}")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "404", description = "DISPUTE_NOT_FOUND")
	public AdminDisputeView get(@PathVariable UUID disputeId) {
		return disputes.detail(disputeId);
	}

	@Operation(operationId = "adminGetDisputeTranscript",
			summary = "The chat of the trade (UC-AD-06 step 2); each read writes an audit row (FR-AD-03)")
	@PreAuthorize(AdminPermissions.DISPUTES_DECIDE)
	@GetMapping("/{disputeId}/transcript")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "404", description = "DISPUTE_NOT_FOUND")
	public List<TranscriptLine> transcript(@PathVariable UUID disputeId) {
		return disputes.transcript(CurrentUser.requireId(), disputeId);
	}

	@Operation(operationId = "adminClaimDispute", summary = "Take an OPEN dispute: IN_REVIEW, assigned to me")
	@PreAuthorize(AdminPermissions.DISPUTES_DECIDE)
	@PostMapping("/{disputeId}/claim")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "403", description = "SAME_OPERATOR_FORBIDDEN: the moderator is a party (E2)")
	@ApiResponse(responseCode = "404", description = "DISPUTE_NOT_FOUND")
	@ApiResponse(responseCode = "409", description = "DISPUTE_STATUS_CONFLICT | VERSION_CONFLICT")
	public AdminDisputeView claim(@PathVariable UUID disputeId, @Valid @RequestBody VersionOnly request) {
		return disputes.claim(CurrentUser.requireId(), disputeId, request.version());
	}

	@Operation(operationId = "adminAddDisputeEvidence", summary = "Attach a note or photos of my own (step 3)")
	@PreAuthorize(AdminPermissions.DISPUTES_DECIDE)
	@PostMapping("/{disputeId}/evidence")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "404", description = "DISPUTE_NOT_FOUND")
	@ApiResponse(responseCode = "409", description = "DISPUTE_STATUS_CONFLICT")
	@ApiResponse(responseCode = "422", description = "IMAGE_INVALID")
	public AdminDisputeView addEvidence(@PathVariable UUID disputeId, @Valid @RequestBody AddEvidence request) {
		return disputes.addStaffEvidence(CurrentUser.requireId(), disputeId, request.text(), request.images());
	}

	@Operation(operationId = "adminResolveDispute",
			summary = "UPHELD or REJECTED with actions; REFUND/RELEASE wait for Finance, the rest apply now "
					+ "(UC-AD-06 steps 4-8)")
	@PreAuthorize(AdminPermissions.DISPUTES_DECIDE)
	@PostMapping("/{disputeId}/resolution")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "400", description = "REASON_REQUIRED: note blank")
	@ApiResponse(responseCode = "403", description = "SAME_OPERATOR_FORBIDDEN: not the assigned moderator")
	@ApiResponse(responseCode = "404", description = "DISPUTE_NOT_FOUND")
	@ApiResponse(responseCode = "409",
			description = "DISPUTE_STATUS_CONFLICT: not IN_REVIEW or a proposal waits "
					+ "| PAYMENT_ALREADY_RELEASED: REFUND after release (E3) | NO_HELD_MONEY: REFUND but Nearby holds "
					+ "no money (E5) | DISPUTE_ACTION_NOT_APPLICABLE: SELLER_REFUND or CANCEL_TRADE does not fit "
					+ "where the money is, details.reason (E6) | VERSION_CONFLICT")
	@ApiResponse(responseCode = "422",
			description = "INVALID_DISPUTE_ACTION: two of REFUND, RELEASE, SELLER_REFUND, CANCEL_TRADE, an action that "
					+ "does not fit the type (R19), or SELLER_REFUND without UPHELD")
	public AdminDisputeView resolve(@PathVariable UUID disputeId, @Valid @RequestBody DisputeResolution request) {
		return disputes.decide(disputeId, new Decision(CurrentUser.requireId(), request.version(), request.outcome(),
				Set.copyOf(request.chosenActions()), request.note(), request.paymentVerified()));
	}

	@Operation(operationId = "adminExtendSellerRefund",
			summary = "Give the seller one new deadline of seller_refund.pay_days (ESCALATED → REQUESTED, once; "
					+ "UC-AD-06 A7)")
	@PreAuthorize(AdminPermissions.DISPUTES_DECIDE)
	@PostMapping("/{disputeId}/seller-refund/extend")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "404", description = "SELLER_REFUND_NOT_FOUND")
	@ApiResponse(responseCode = "409",
			description = "SELLER_REFUND_STATE_CONFLICT: not ESCALATED or already extended | VERSION_CONFLICT")
	@ApiResponse(responseCode = "422", description = "REASON_REQUIRED")
	public SellerRefundView extendSellerRefund(@PathVariable UUID disputeId,
			@Valid @RequestBody SellerRefundStaffAction request) {
		return sellerRefunds.extend(CurrentUser.requireId(), disputeId, request.version(), request.reason());
	}

	@Operation(operationId = "adminCompleteSellerRefund",
			summary = "The admin checked that the money arrived (ESCALATED → COMPLETED; UC-AD-06 A7)")
	@PreAuthorize(AdminPermissions.DISPUTES_DECIDE)
	@PostMapping("/{disputeId}/seller-refund/complete")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "404", description = "SELLER_REFUND_NOT_FOUND")
	@ApiResponse(responseCode = "409", description = "SELLER_REFUND_STATE_CONFLICT: not ESCALATED | VERSION_CONFLICT")
	@ApiResponse(responseCode = "422", description = "REASON_REQUIRED")
	public SellerRefundView completeSellerRefund(@PathVariable UUID disputeId,
			@Valid @RequestBody SellerRefundStaffAction request) {
		return sellerRefunds.complete(CurrentUser.requireId(), disputeId, request.version(), request.reason());
	}

	@Operation(operationId = "adminCloseSellerRefund",
			summary = "Close a refund that cannot be collected (ESCALATED → CLOSED); a sanction, if any, is issued "
					+ "separately (FR-MD-05)")
	@PreAuthorize(AdminPermissions.DISPUTES_DECIDE)
	@PostMapping("/{disputeId}/seller-refund/close")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "404", description = "SELLER_REFUND_NOT_FOUND")
	@ApiResponse(responseCode = "409", description = "SELLER_REFUND_STATE_CONFLICT: not ESCALATED | VERSION_CONFLICT")
	@ApiResponse(responseCode = "422", description = "REASON_REQUIRED")
	public SellerRefundView closeSellerRefund(@PathVariable UUID disputeId,
			@Valid @RequestBody SellerRefundStaffAction request) {
		return sellerRefunds.close(CurrentUser.requireId(), disputeId, request.version(), request.reason());
	}

	@Operation(operationId = "adminApproveDisputeProposal",
			summary = "Finance approves the money action; it runs now and the dispute is resolved (D7)")
	@PreAuthorize(AdminPermissions.DISPUTES_APPROVE_MONEY)
	@PostMapping("/{disputeId}/approve")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "403",
			description = "SAME_OPERATOR_FORBIDDEN: the proposer or a party cannot approve (two-person rule)")
	@ApiResponse(responseCode = "404", description = "DISPUTE_NOT_FOUND")
	@ApiResponse(responseCode = "409", description = "DISPUTE_STATUS_CONFLICT: no proposal waits "
			+ "| PAYMENT_ALREADY_RELEASED (E3) | VERSION_CONFLICT")
	public AdminDisputeView approve(@PathVariable UUID disputeId, @Valid @RequestBody VersionOnly request) {
		return disputes.approve(CurrentUser.requireId(), disputeId, request.version());
	}

	@Operation(operationId = "adminRejectDisputeProposal",
			summary = "Finance sends the proposal back; the dispute stays IN_REVIEW without it (UC-AD-06 A4)")
	@PreAuthorize(AdminPermissions.DISPUTES_APPROVE_MONEY)
	@PostMapping("/{disputeId}/reject-proposal")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "400", description = "REASON_REQUIRED")
	@ApiResponse(responseCode = "403", description = "SAME_OPERATOR_FORBIDDEN")
	@ApiResponse(responseCode = "404", description = "DISPUTE_NOT_FOUND")
	@ApiResponse(responseCode = "409", description = "DISPUTE_STATUS_CONFLICT | VERSION_CONFLICT")
	public AdminDisputeView rejectProposal(@PathVariable UUID disputeId, @Valid @RequestBody RejectProposal request) {
		return disputes.rejectProposal(CurrentUser.requireId(), disputeId, request.version(), request.reason());
	}

}

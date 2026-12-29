package vn.edu.uit.nearby.nearby_backend.moderation.web;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import vn.edu.uit.nearby.nearby_backend.moderation.application.DisputeService;
import vn.edu.uit.nearby.nearby_backend.moderation.application.DisputeService.PartyDisputeView;
import vn.edu.uit.nearby.nearby_backend.moderation.application.SellerRefundService;
import vn.edu.uit.nearby.nearby_backend.moderation.application.SellerRefundService.SellerRefundView;
import vn.edu.uit.nearby.nearby_backend.moderation.web.ModerationRequests.AddEvidence;
import vn.edu.uit.nearby.nearby_backend.moderation.web.ModerationRequests.OpenDisputeForm;
import vn.edu.uit.nearby.nearby_backend.moderation.web.ModerationRequests.SellerRefundNotReceived;
import vn.edu.uit.nearby.nearby_backend.moderation.web.ModerationRequests.SellerRefundSent;
import vn.edu.uit.nearby.nearby_backend.payment.RefundTransfers.TransferQr;
import vn.edu.uit.nearby.nearby_backend.shared.constant.ApiPaths;
import vn.edu.uit.nearby.nearby_backend.shared.security.CurrentUser;
import vn.edu.uit.nearby.nearby_backend.shared.web.CursorPage;

/**
 * A35 "Báo cáo vấn đề" of a trade, a review or a no-show (FR-MD-03, UC-SP-02, UC-SP-03).
 * Someone else's dispute is 404 (FR-ID-18).
 */
@Tag(name = "Disputes",
		description = "Open, follow and withdraw a dispute; follow a seller's direct refund (FR-MD-03, FR-MD-07, "
				+ "UC-SP-02/03, UC-AD-06 A5; A35, A22)")
@RestController
public class DisputeController {

	private final DisputeService disputes;

	private final SellerRefundService sellerRefunds;

	public DisputeController(DisputeService disputes, SellerRefundService sellerRefunds) {
		this.disputes = disputes;
		this.sellerRefunds = sellerRefunds;
	}

	@Operation(operationId = "openDispute",
			summary = "Open a dispute; an ACCEPTED trade is put on hold and reputation changes are frozen "
					+ "(UC-SP-02 steps 1-6, UC-SP-03)")
	@PostMapping(ApiPaths.DISPUTES_BASE)
	@ResponseStatus(HttpStatus.CREATED)
	@ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: the id the type needs is missing")
	@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: account not ACTIVE")
	@ApiResponse(responseCode = "404",
			description = "TRANSACTION_NOT_FOUND | REVIEW_NOT_FOUND | "
					+ "APPOINTMENT_NOT_FOUND: unknown or the caller is not the party who may dispute it")
	@ApiResponse(responseCode = "409",
			description = "DISPUTE_OPEN: one is already open on it (R11) "
					+ "| DISPUTE_WINDOW_CLOSED: dispute.window_days = 7 passed (D6) | TX_STATE_CONFLICT")
	@ApiResponse(responseCode = "422", description = "IMAGE_INVALID: a photo is not the caller's READY photo")
	public PartyDisputeView open(@Valid @RequestBody OpenDisputeForm request) {
		return disputes.open(request.toOpenDispute(CurrentUser.requireId()));
	}

	@Operation(operationId = "listMyDisputes", summary = "Disputes I raised or that are against me, newest first")
	@GetMapping(ApiPaths.DISPUTES_BASE)
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "400", description = "INVALID_CURSOR")
	public CursorPage<PartyDisputeView> mine(@RequestParam(required = false) @Nullable String cursor,
			@RequestParam(required = false) @Nullable Integer limit) {
		return disputes.mine(CurrentUser.requireId(), cursor, limit);
	}

	@Operation(operationId = "getDispute", summary = "One dispute with the evidence I sent (plan D9)")
	@GetMapping(ApiPaths.DISPUTE_DETAIL)
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "404", description = "DISPUTE_NOT_FOUND: unknown or not a party")
	public PartyDisputeView get(@PathVariable UUID disputeId) {
		return disputes.ofParty(CurrentUser.requireId(), disputeId);
	}

	@Operation(operationId = "addDisputeEvidence",
			summary = "Add a text and/or up to 3 photos while the dispute is OPEN or IN_REVIEW (FR-MD-03)")
	@PostMapping(ApiPaths.DISPUTE_DETAIL + "/evidence")
	@ResponseStatus(HttpStatus.CREATED)
	@ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: neither text nor photos")
	@ApiResponse(responseCode = "404", description = "DISPUTE_NOT_FOUND: unknown or not a party")
	@ApiResponse(responseCode = "409", description = "DISPUTE_STATUS_CONFLICT: already resolved or withdrawn")
	@ApiResponse(responseCode = "422", description = "IMAGE_INVALID")
	public PartyDisputeView addEvidence(@PathVariable UUID disputeId, @Valid @RequestBody AddEvidence request) {
		return disputes.addEvidence(CurrentUser.requireId(), disputeId, request.text(), request.images());
	}

	@Operation(operationId = "getSellerRefundQr",
			summary = "The seller's VietQR to the buyer's payout account for the whole refund, memo HT-<code> "
					+ "(SRS 1.2 FR-MD-07, UC-AD-06 A5)")
	@GetMapping(ApiPaths.DISPUTE_SELLER_REFUND + "/qr")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: the buyer asked")
	@ApiResponse(responseCode = "404", description = "SELLER_REFUND_NOT_FOUND: none, or not a party")
	@ApiResponse(responseCode = "409",
			description = "SELLER_REFUND_STATE_CONFLICT: not REQUESTED or ESCALATED, or the buyer has no account")
	@ApiResponse(responseCode = "503", description = "PAYOUT_ACCOUNT_UNAVAILABLE: PAYMENT_AES_KEY not set")
	public TransferQr sellerRefundQr(@PathVariable UUID disputeId) {
		return sellerRefunds.qr(CurrentUser.requireId(), disputeId);
	}

	@Operation(operationId = "reportSellerRefundSent",
			summary = "The seller: \"Tôi đã hoàn tiền\" with 1-3 photos; while the buyer has no account only CASH "
					+ "(tab:sm-seller-refund → SENT)")
	@PostMapping(ApiPaths.DISPUTE_SELLER_REFUND + "/sent")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: method missing, 0 or more than 3 photos")
	@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: the buyer asked")
	@ApiResponse(responseCode = "404", description = "SELLER_REFUND_NOT_FOUND")
	@ApiResponse(responseCode = "409", description = "SELLER_REFUND_STATE_CONFLICT")
	@ApiResponse(responseCode = "422", description = "IMAGE_INVALID: a photo is not the caller's READY, unused photo")
	public SellerRefundView sellerRefundSent(@PathVariable UUID disputeId,
			@Valid @RequestBody SellerRefundSent request) {
		return sellerRefunds.reportSent(CurrentUser.requireId(), disputeId, request.method(), request.imageIds());
	}

	@Operation(operationId = "confirmSellerRefund",
			summary = "The buyer: \"Đã nhận tiền\" (SENT → COMPLETED; a VietQR row then shows sellerRefundedAt)")
	@PostMapping(ApiPaths.DISPUTE_SELLER_REFUND + "/confirm")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: the seller asked")
	@ApiResponse(responseCode = "404", description = "SELLER_REFUND_NOT_FOUND")
	@ApiResponse(responseCode = "409", description = "SELLER_REFUND_STATE_CONFLICT: not SENT")
	public SellerRefundView confirmSellerRefund(@PathVariable UUID disputeId) {
		return sellerRefunds.confirm(CurrentUser.requireId(), disputeId);
	}

	@Operation(operationId = "reportSellerRefundNotReceived",
			summary = "The buyer: \"Chưa nhận được\" with a note; Nearby staff take over (SENT → ESCALATED)")
	@PostMapping(ApiPaths.DISPUTE_SELLER_REFUND + "/not-received")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: the seller asked")
	@ApiResponse(responseCode = "404", description = "SELLER_REFUND_NOT_FOUND")
	@ApiResponse(responseCode = "409", description = "SELLER_REFUND_STATE_CONFLICT: not SENT")
	@ApiResponse(responseCode = "422", description = "REASON_REQUIRED: note blank")
	public SellerRefundView sellerRefundNotReceived(@PathVariable UUID disputeId,
			@Valid @RequestBody SellerRefundNotReceived request) {
		return sellerRefunds.reportNotReceived(CurrentUser.requireId(), disputeId, request.note());
	}

	@Operation(operationId = "withdrawDispute",
			summary = "The one who raised it withdraws it while OPEN; the trade resumes, reputation unfreezes "
					+ "(tab:sm-moderation OPEN → WITHDRAWN)")
	@PostMapping(ApiPaths.DISPUTE_DETAIL + "/withdraw")
	@ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "404", description = "DISPUTE_NOT_FOUND: unknown or not the one who raised it")
	@ApiResponse(responseCode = "409", description = "DISPUTE_STATUS_CONFLICT: not OPEN any more")
	public PartyDisputeView withdraw(@PathVariable UUID disputeId) {
		return disputes.withdraw(CurrentUser.requireId(), disputeId);
	}

}

package vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

@DisplayName("Seller refund: every row of tab:sm-seller-refund (SRS 1.2 FR-MD-07, UC-AD-06 A5-A7)")
class SellerRefundTests {

	private static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");

	private static final SellerRefundPolicy POLICY = new SellerRefundPolicy(Duration.ofDays(3), Duration.ofDays(7),
			Duration.ofHours(24), Duration.ofHours(24), Duration.ofHours(72));

	private static final List<String> PROOF = List.of("evidence/clean/a.jpg");

	private final UUID seller = UUID.randomUUID();

	private final UUID buyer = UUID.randomUUID();

	private final UUID staff = UUID.randomUUID();

	private SellerRefund requested() {
		return SellerRefund.request(terms(), true, POLICY, NOW);
	}

	private SellerRefund waiting() {
		return SellerRefund.request(terms(), false, POLICY, NOW);
	}

	private SellerRefundTerms terms() {
		return new SellerRefundTerms(UUID.randomUUID(), UUID.randomUUID(), null, seller, buyer, 2_000);
	}

	private SellerRefund sent() {
		SellerRefund refund = requested();
		refund.reportSent(seller, SellerRefundMethod.BANK_TRANSFER, PROOF, NOW.plusSeconds(60));
		return refund;
	}

	private SellerRefund escalated() {
		SellerRefund refund = requested();
		refund.escalateIfOverdue(NOW.plus(Duration.ofDays(3)));
		return refund;
	}

	@Nested
	@DisplayName("creation and the account wait")
	class Creation {

		@Test
		@DisplayName("buyer with an account: REQUESTED, due after seller_refund.pay_days; memo HT-<8 chars>")
		void requestedWithAccount() {
			SellerRefund refund = requested();

			assertThat(refund.getStatus()).isEqualTo(SellerRefundStatus.REQUESTED);
			assertThat(refund.getDueAt()).isEqualTo(NOW.plus(Duration.ofDays(3)));
			assertThat(refund.transferMemo()).matches("HT-[0-9A-F]{8}");
		}

		@Test
		@DisplayName("buyer without an account: WAITING_ACCOUNT until account_wait_days, no deadline yet")
		void waitingWithoutAccount() {
			SellerRefund refund = waiting();

			assertThat(refund.getStatus()).isEqualTo(SellerRefundStatus.WAITING_ACCOUNT);
			assertThat(refund.getDueAt()).isNull();
			assertThat(refund.getAccountDeadlineAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
		}

		@Test
		@DisplayName("PayoutAccountSaved: WAITING_ACCOUNT → REQUESTED, the deadline starts then; twice changes nothing")
		void accountAdded() {
			SellerRefund refund = waiting();
			Instant later = NOW.plus(Duration.ofDays(2));

			assertThat(refund.accountAdded(POLICY, later)).isTrue();
			assertThat(refund.accountAdded(POLICY, later)).isFalse();
			assertThat(refund.getDueAt()).isEqualTo(later.plus(Duration.ofDays(3)));
		}

		@Test
		@DisplayName("no account after 7 days: CLOSED (NO_ACCOUNT), not a second earlier")
		void closesWithoutAccount() {
			SellerRefund refund = waiting();

			assertThat(refund.closeIfNoAccount(NOW.plus(Duration.ofDays(7)).minusSeconds(1))).isFalse();
			assertThat(refund.closeIfNoAccount(NOW.plus(Duration.ofDays(7)))).isTrue();
			assertThat(refund.getCloseReason()).isEqualTo(RefundCloseReason.NO_ACCOUNT);
			assertThat(refund.getStatus().isOpen()).isFalse();
		}

		@Test
		@DisplayName("while WAITING_ACCOUNT the seller may hand over cash, not a bank transfer")
		void cashWhileWaiting() {
			SellerRefund refund = waiting();

			assertThatThrownBy(() -> refund.reportSent(seller, SellerRefundMethod.BANK_TRANSFER, PROOF, NOW))
				.hasFieldOrPropertyWithValue("code", "SELLER_REFUND_STATE_CONFLICT");
			refund.reportSent(seller, SellerRefundMethod.CASH, PROOF, NOW);
			assertThat(refund.getStatus()).isEqualTo(SellerRefundStatus.SENT);
		}

	}

	@Nested
	@DisplayName("seller and buyer")
	class Parties {

		@Test
		@DisplayName("reporting needs the seller and 1-3 photos")
		void reportNeedsSellerAndPhotos() {
			SellerRefund refund = requested();

			assertThatThrownBy(() -> refund.reportSent(buyer, SellerRefundMethod.CASH, PROOF, NOW))
				.hasFieldOrPropertyWithValue("code", "ACCESS_DENIED");
			assertThatThrownBy(() -> refund.reportSent(seller, SellerRefundMethod.CASH, List.of(), NOW))
				.hasFieldOrPropertyWithValue("code", "VALIDATION_FAILED");
			assertThatThrownBy(
					() -> refund.reportSent(seller, SellerRefundMethod.CASH, List.of("a", "b", "c", "d"), NOW))
				.hasFieldOrPropertyWithValue("code", "VALIDATION_FAILED");
			refund.reportSent(seller, SellerRefundMethod.BANK_TRANSFER, List.of("a", "b", "c"), NOW);
			assertThat(refund.proofKeys()).containsExactly("a", "b", "c");
		}

		@Test
		@DisplayName("the buyer confirms: SENT → COMPLETED (BUYER_CONFIRMED); the seller cannot")
		void buyerConfirms() {
			SellerRefund refund = sent();

			assertThatThrownBy(() -> refund.confirmReceived(seller, NOW)).hasFieldOrPropertyWithValue("code",
					"ACCESS_DENIED");
			refund.confirmReceived(buyer, NOW.plusSeconds(120));
			assertThat(refund.getCompletion()).isEqualTo(RefundCompletion.BUYER_CONFIRMED);
			assertThat(refund.getCompletedAt()).isNotNull();
		}

		@Test
		@DisplayName("confirming before the seller reported is 409 SELLER_REFUND_STATE_CONFLICT")
		void confirmBeforeSent() {
			assertThatThrownBy(() -> requested().confirmReceived(buyer, NOW)).hasFieldOrPropertyWithValue("code",
					"SELLER_REFUND_STATE_CONFLICT");
		}

		@Test
		@DisplayName("\"Chưa nhận được\" needs a note and goes to the admin (NOT_RECEIVED)")
		void notReceived() {
			SellerRefund refund = sent();

			assertThatThrownBy(() -> refund.reportNotReceived(buyer, " ", NOW)).hasFieldOrPropertyWithValue("code",
					"REASON_REQUIRED");
			refund.reportNotReceived(buyer, "Chưa thấy tiền về", NOW);
			assertThat(refund.getStatus()).isEqualTo(SellerRefundStatus.ESCALATED);
			assertThat(refund.getEscalationReason()).isEqualTo(EscalationReason.NOT_RECEIVED);
			assertThat(refund.getBuyerNote()).isEqualTo("Chưa thấy tiền về");
		}

		@Test
		@DisplayName("a late payment after escalation is SENT again and the buyer is reminded anew")
		void latePayment() {
			SellerRefund refund = escalated();

			refund.reportSent(seller, SellerRefundMethod.BANK_TRANSFER, PROOF, NOW.plus(Duration.ofDays(4)));

			assertThat(refund.getStatus()).isEqualTo(SellerRefundStatus.SENT);
			assertThat(refund.getBuyerRemindedAt()).isNull();
		}

	}

	@Nested
	@DisplayName("job: deadlines and reminders")
	class Job {

		@Test
		@DisplayName("overdue at the deadline, not a second earlier: ESCALATED (OVERDUE)")
		void overdue() {
			SellerRefund refund = requested();

			assertThat(refund.escalateIfOverdue(NOW.plus(Duration.ofDays(3)).minusSeconds(1))).isFalse();
			assertThat(refund.escalateIfOverdue(NOW.plus(Duration.ofDays(3)))).isTrue();
			assertThat(refund.getEscalationReason()).isEqualTo(EscalationReason.OVERDUE);
			assertThat(refund.escalateIfOverdue(NOW.plus(Duration.ofDays(4)))).isFalse();
		}

		@Test
		@DisplayName("the seller is reminded once, 24 h before the deadline")
		void sellerReminder() {
			SellerRefund refund = requested();
			Instant reminder = NOW.plus(Duration.ofDays(2));

			assertThat(refund.remindSellerIfDue(POLICY, reminder.minusSeconds(1))).isFalse();
			assertThat(refund.remindSellerIfDue(POLICY, reminder)).isTrue();
			assertThat(refund.remindSellerIfDue(POLICY, reminder.plusSeconds(60))).isFalse();
		}

		@Test
		@DisplayName("the buyer is reminded once after 24 h; after 72 h silence counts as received (AUTO_CONFIRMED)")
		void buyerReminderAndAutoConfirm() {
			SellerRefund refund = sent();
			Instant sentAt = refund.getSentAt();

			assertThat(refund.remindBuyerIfDue(POLICY, sentAt.plus(Duration.ofHours(24)))).isTrue();
			assertThat(refund.remindBuyerIfDue(POLICY, sentAt.plus(Duration.ofHours(25)))).isFalse();
			assertThat(refund.autoConfirmIfDue(POLICY, sentAt.plus(Duration.ofHours(72)).minusSeconds(1))).isFalse();
			assertThat(refund.autoConfirmIfDue(POLICY, sentAt.plus(Duration.ofHours(72)))).isTrue();
			assertThat(refund.getCompletion()).isEqualTo(RefundCompletion.AUTO_CONFIRMED);
		}

	}

	@Nested
	@DisplayName("admin on an ESCALATED refund")
	class Admin {

		@Test
		@DisplayName("extend once: REQUESTED with a new deadline; a second extension is refused")
		void extendOnce() {
			SellerRefund refund = escalated();
			Instant at = NOW.plus(Duration.ofDays(4));

			refund.extend(staff, POLICY, at);

			assertThat(refund.getStatus()).isEqualTo(SellerRefundStatus.REQUESTED);
			assertThat(refund.getDueAt()).isEqualTo(at.plus(Duration.ofDays(3)));
			assertThat(refund.getHandledBy()).isEqualTo(staff);
			refund.escalateIfOverdue(at.plus(Duration.ofDays(3)));
			assertThatThrownBy(() -> refund.extend(staff, POLICY, at.plus(Duration.ofDays(5))))
				.hasFieldOrPropertyWithValue("code", "SELLER_REFUND_STATE_CONFLICT");
		}

		@Test
		@DisplayName("confirm paid (ADMIN_CONFIRMED) or close (UNCOLLECTABLE); both final")
		void completeOrClose() {
			SellerRefund paid = escalated();
			paid.completeByAdmin(staff, NOW);
			assertThat(paid.getCompletion()).isEqualTo(RefundCompletion.ADMIN_CONFIRMED);

			SellerRefund lost = escalated();
			lost.closeByAdmin(staff, NOW);
			assertThat(lost.getCloseReason()).isEqualTo(RefundCloseReason.UNCOLLECTABLE);
			assertThatThrownBy(() -> lost.completeByAdmin(staff, NOW)).hasFieldOrPropertyWithValue("code",
					"SELLER_REFUND_STATE_CONFLICT");
		}

		@Test
		@DisplayName("admin actions need ESCALATED")
		void needsEscalated() {
			assertThatThrownBy(() -> requested().closeByAdmin(staff, NOW)).hasFieldOrPropertyWithValue("code",
					"SELLER_REFUND_STATE_CONFLICT");
			assertThatThrownBy(() -> sent().completeByAdmin(staff, NOW)).hasFieldOrPropertyWithValue("code",
					"SELLER_REFUND_STATE_CONFLICT");
		}

	}

	@Test
	@DisplayName("terms: positive amount, two different people")
	void termsAreChecked() {
		assertThatThrownBy(() -> new SellerRefundTerms(UUID.randomUUID(), UUID.randomUUID(), null, seller, buyer, 0))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SellerRefundTerms(UUID.randomUUID(), UUID.randomUUID(), null, seller, seller, 10))
			.isInstanceOf(IllegalArgumentException.class);
	}

}

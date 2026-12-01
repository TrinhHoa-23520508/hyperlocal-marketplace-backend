package vn.edu.uit.nearby.nearby_backend.transaction.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.edu.uit.nearby.nearby_backend.transaction.domain.TransactionFixtures.NOW;
import static vn.edu.uit.nearby.nearby_backend.transaction.domain.TransactionFixtures.TIMINGS;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TradeActionsTests {

	@Test
	@DisplayName("OFFERED: the seller accepts or rejects until 48 h; the buyer withdraws")
	void offered() {
		Transaction offer = TransactionFixtures.offered();

		assertThat(TradeActions.available(offer, TradeRole.SELLER, NOW, TIMINGS)).containsExactly("ACCEPT", "REJECT");
		assertThat(TradeActions.available(offer, TradeRole.SELLER, NOW.plus(Duration.ofHours(48)), TIMINGS)).isEmpty();
		assertThat(TradeActions.available(offer, TradeRole.BUYER, NOW, TIMINGS)).containsExactly("WITHDRAW");
	}

	@Test
	@DisplayName("ACCEPTED: confirm own side, mark sold, cancel before any confirmation, propose a meeting")
	void accepted() {
		Transaction accepted = TransactionFixtures.accepted();

		assertThat(TradeActions.available(accepted, TradeRole.SELLER, NOW, TIMINGS)).containsExactly("CONFIRM_HANDOVER",
				"MARK_SOLD", "CANCEL", "PROPOSE_APPOINTMENT");
		assertThat(TradeActions.available(accepted, TradeRole.BUYER, NOW, TIMINGS)).containsExactly("CONFIRM_RECEIPT",
				"CANCEL", "PROPOSE_APPOINTMENT");
	}

	@Test
	@DisplayName("a marked sale: the buyer may deny within 72 h; the seller has nothing left to confirm")
	void markedSale() {
		Transaction sale = TransactionFixtures.markedSold();

		assertThat(TradeActions.available(sale, TradeRole.BUYER, NOW, TIMINGS)).containsExactly("CONFIRM_RECEIPT",
				"DENY_SALE", "PROPOSE_APPOINTMENT");
		assertThat(TradeActions.available(sale, TradeRole.BUYER, NOW.plus(Duration.ofHours(72)), TIMINGS))
			.containsExactly("CONFIRM_RECEIPT", "PROPOSE_APPOINTMENT");
		assertThat(TradeActions.available(sale, TradeRole.SELLER, NOW, TIMINGS)).containsExactly("PROPOSE_APPOINTMENT");
	}

	@Test
	@DisplayName("held or final: no actions")
	void heldOrFinal() {
		Transaction held = TransactionFixtures.accepted();
		held.hold(Actor.system(), null, NOW);

		assertThat(TradeActions.available(held, TradeRole.BUYER, NOW, TIMINGS)).isEmpty();
		assertThat(TradeActions.available(TransactionFixtures.completed(), TradeRole.SELLER, NOW, TIMINGS)).isEmpty();
	}

}

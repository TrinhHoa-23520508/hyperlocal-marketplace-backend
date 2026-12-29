package vn.edu.uit.nearby.nearby_backend.payment.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.edu.uit.nearby.nearby_backend.payment.RefundTransfers;
import vn.edu.uit.nearby.nearby_backend.payment.domain.VietQrPayload;
import vn.edu.uit.nearby.nearby_backend.payment.infrastructure.PaymentRepository;
import vn.edu.uit.nearby.nearby_backend.payment.infrastructure.PayoutAccountRepository;

/**
 * {@link RefundTransfers} for Moderation (FR-MD-07, SRS 1.2).
 */
@Service
class RefundTransferService implements RefundTransfers {

	private final PayoutAccountRepository accounts;

	private final PaymentRepository payments;

	private final PayoutAccountKey key;

	RefundTransferService(PayoutAccountRepository accounts, PaymentRepository payments, PayoutAccountKey key) {
		this.accounts = accounts;
		this.payments = payments;
		this.key = key;
	}

	@Override
	@Transactional(readOnly = true)
	public boolean hasPayoutAccount(UUID userId) {
		return accounts.findActiveByUserId(userId).isPresent();
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<TransferQr> transferQrTo(UUID payeeId, long amount, String memo) {
		return accounts.findActiveByUserId(payeeId).map(account -> {
			String payload = VietQrPayload.of(account.getBankBin(), account.number(key.requireCipher()).digits(),
					amount, memo);
			return new TransferQr(payload, account.getBankName(), account.maskedNumber(),
					account.getAccountHolderName(), amount, memo);
		});
	}

	@Override
	@Transactional
	public void markSellerRefunded(UUID paymentId, Instant at) {
		payments.findLockedById(paymentId).ifPresent(payment -> {
			payment.markSellerRefunded(at);
			payments.saveAndFlush(payment);
		});
	}

}

package vn.edu.uit.nearby.nearby_backend.payment.infrastructure;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import vn.edu.uit.nearby.nearby_backend.payment.domain.Payout;
import vn.edu.uit.nearby.nearby_backend.payment.domain.PayoutStatus;

public interface PayoutRepository extends JpaRepository<Payout, UUID> {

	Optional<Payout> findByPaymentId(UUID paymentId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT p FROM Payout p WHERE p.id = :id")
	Optional<Payout> findLockedById(@Param("id") UUID id);

	/**
	 * PENDING payouts due by {@code now}, locked in id order so two Finance users cannot
	 * put one payout in two batches.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT p FROM Payout p
			WHERE p.status = vn.edu.uit.nearby.nearby_backend.payment.domain.PayoutStatus.PENDING
			  AND p.scheduledAt <= :now
			ORDER BY p.id""")
	List<Payout> findLockedDuePending(@Param("now") Instant now);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT p FROM Payout p WHERE p.batchRef = :batchRef ORDER BY p.id")
	List<Payout> findLockedByBatchRef(@Param("batchRef") String batchRef);

	List<Payout> findByBatchRefOrderById(String batchRef);

	List<Payout> findBySellerIdAndStatus(UUID sellerId, PayoutStatus status);

	@Query("SELECT count(p) FROM Payout p WHERE p.sellerId = :sellerId AND p.status IN :statuses")
	long countBySellerInStatus(@Param("sellerId") UUID sellerId, @Param("statuses") Collection<PayoutStatus> statuses);

}

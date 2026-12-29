package vn.edu.uit.nearby.nearby_backend.moderation.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefund;
import vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundStatus;

public interface SellerRefundRepository extends JpaRepository<SellerRefund, UUID> {

	Optional<SellerRefund> findByDisputeId(UUID disputeId);

	List<SellerRefund> findByDisputeIdIn(Collection<UUID> disputeIds);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT r FROM SellerRefund r WHERE r.disputeId = :disputeId")
	Optional<SellerRefund> findLockedByDisputeId(@Param("disputeId") UUID disputeId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT r FROM SellerRefund r WHERE r.id = :id")
	Optional<SellerRefund> findLockedById(@Param("id") UUID id);

	/**
	 * {@code PayoutAccountSaved}: the buyer's refunds that wait for an account.
	 */
	@Query("""
			SELECT r.id FROM SellerRefund r
			WHERE r.buyerId = :buyerId
			  AND r.status = vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundStatus.WAITING_ACCOUNT""")
	List<UUID> findWaitingIdsOfBuyer(@Param("buyerId") UUID buyerId);

	/**
	 * The 5-minute job: refunds that a deadline, a reminder or the auto-confirmation can
	 * still move, oldest first.
	 */
	@Query("""
			SELECT r.id FROM SellerRefund r
			WHERE r.status IN (vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundStatus.WAITING_ACCOUNT,
			                   vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundStatus.REQUESTED,
			                   vn.edu.uit.nearby.nearby_backend.moderation.domain.sellerrefund.SellerRefundStatus.SENT)
			ORDER BY r.createdAt, r.id""")
	List<UUID> findMovingIds(Pageable page);

	boolean existsBySellerIdAndStatusIn(UUID sellerId, Collection<SellerRefundStatus> statuses);

}

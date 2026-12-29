package vn.edu.uit.nearby.nearby_backend.moderation.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.extern.slf4j.Slf4j;
import vn.edu.uit.nearby.nearby_backend.moderation.infrastructure.SellerRefundRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;

/**
 * {@code tab:sm-seller-refund} rows moved by time (SRS 1.2 FR-MD-07): the account wait,
 * the seller's deadline, both reminders and the auto-confirmation. Every 5 minutes, one
 * transaction and row lock per refund, so a seller reporting the refund while the job
 * runs is never overwritten and a second run sends nothing twice.
 */
@Slf4j
@Component
public class SellerRefundJobs {

	private final SellerRefundRepository refunds;

	private final SellerRefundService service;

	private final TransactionTemplate perRow;

	private final Clock clock;

	SellerRefundJobs(SellerRefundRepository refunds, SellerRefundService service,
			PlatformTransactionManager transactionManager, Clock clock) {
		this.refunds = refunds;
		this.service = service;
		this.clock = clock;
		this.perRow = new TransactionTemplate(transactionManager);
		this.perRow.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	@Scheduled(cron = ModerationJobs.EVERY_5_MINUTES, zone = ModerationJobs.VIETNAM_ZONE)
	@SchedulerLock(name = "moderation.SellerRefundJobs.advance")
	public void advance() {
		advanceAt(clock.instant().truncatedTo(ChronoUnit.MILLIS));
	}

	/**
	 * @return how many refunds moved or were reminded
	 */
	public int advanceAt(Instant now) {
		int changed = 0;
		int page = 0;
		List<UUID> batch;
		do {
			batch = refunds.findMovingIds(PageRequest.of(page++, ModerationJobs.BATCH_SIZE));
			for (UUID refundId : batch) {
				if (Boolean.TRUE.equals(perRow.execute(status -> service.advance(refundId, now)))) {
					changed++;
				}
			}
		}
		while (batch.size() == ModerationJobs.BATCH_SIZE);
		if (changed > 0) {
			log.info("Seller refunds moved or reminded: {}", changed);
		}
		return changed;
	}

}

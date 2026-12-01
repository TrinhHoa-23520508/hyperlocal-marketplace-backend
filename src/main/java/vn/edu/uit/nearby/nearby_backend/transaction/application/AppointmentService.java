package vn.edu.uit.nearby.nearby_backend.transaction.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.edu.uit.nearby.nearby_backend.shared.constant.ErrorCodes;
import vn.edu.uit.nearby.nearby_backend.shared.error.ConflictException;
import vn.edu.uit.nearby.nearby_backend.shared.error.ResourceNotFoundException;
import vn.edu.uit.nearby.nearby_backend.transaction.domain.Actor;
import vn.edu.uit.nearby.nearby_backend.transaction.domain.Appointment;
import vn.edu.uit.nearby.nearby_backend.transaction.domain.Appointment.MeetingPlan;
import vn.edu.uit.nearby.nearby_backend.transaction.domain.AppointmentStatus;
import vn.edu.uit.nearby.nearby_backend.transaction.domain.Transaction;
import vn.edu.uit.nearby.nearby_backend.transaction.domain.TransactionStatus;
import vn.edu.uit.nearby.nearby_backend.transaction.infrastructure.AppointmentRepository;

/**
 * UC-TX-06 appointments (FR-TX-07) and UC-TX-10 no-show (FR-TX-11). The transaction is
 * always locked before the appointment, so commands on one trade run one after the other.
 */
@Service
@Transactional
public class AppointmentService {

	private static final String NO_SHOW_CONTESTED = "NO_SHOW_CONTESTED";

	private final AppointmentRepository appointments;

	private final TransactionTransitions transitions;

	private final TradeEvents events;

	AppointmentService(AppointmentRepository appointments, TransactionTransitions transitions, TradeEvents events) {
		this.appointments = appointments;
		this.transitions = transitions;
		this.events = events;
	}

	/**
	 * A party proposes a meeting for an ACCEPTED transaction. A PROPOSED one is
	 * superseded by the new proposal (reschedule); a CONFIRMED one must be cancelled
	 * first.
	 */
	public Appointment propose(UUID userId, UUID transactionId, MeetingPlan plan) {
		Transaction transaction = transitions.lockForParty(transactionId, userId, null);
		requireAccepted(transaction);
		Instant now = transitions.now();
		Optional<Appointment> live = appointments.findLive(transactionId);
		Appointment proposal;
		if (live.isPresent()) {
			Appointment current = live.get();
			if (current.getStatus() == AppointmentStatus.CONFIRMED) {
				throw new ConflictException(ErrorCodes.INVALID_APPOINTMENT_STATE,
						"Cancel the confirmed meeting before proposing another one.");
			}
			proposal = current.reschedule(userId, plan, now);
			appointments.saveAndFlush(current);
		}
		else {
			proposal = Appointment.propose(transactionId, userId, plan, now);
		}
		Appointment saved = appointments.saveAndFlush(proposal);
		events.appointmentProposed(saved, transaction.counterpartOf(userId));
		return saved;
	}

	/**
	 * A party replaces a PROPOSED appointment with a new time and place (FR-TX-07); the
	 * old one is SUPERSEDED.
	 */
	public Appointment reschedule(UUID userId, UUID appointmentId, MeetingPlan plan) {
		Locked locked = lock(userId, appointmentId);
		requireAccepted(locked.transaction());
		Appointment replacement = locked.appointment().reschedule(userId, plan, transitions.now());
		appointments.saveAndFlush(locked.appointment());
		Appointment saved = appointments.saveAndFlush(replacement);
		events.appointmentProposed(saved, locked.transaction().counterpartOf(userId));
		return saved;
	}

	public Appointment confirm(UUID userId, UUID appointmentId) {
		Locked locked = lock(userId, appointmentId);
		requireAccepted(locked.transaction());
		locked.appointment().confirm(userId, transitions.now());
		events.appointmentConfirmed(locked.appointment(), userId, locked.transaction().counterpartOf(userId));
		return locked.appointment();
	}

	public Appointment decline(UUID userId, UUID appointmentId) {
		Locked locked = lock(userId, appointmentId);
		locked.appointment().decline(userId, transitions.now());
		return locked.appointment();
	}

	public Appointment cancel(UUID userId, UUID appointmentId) {
		Locked locked = lock(userId, appointmentId);
		if (locked.appointment().cancel(userId, transitions.now())) {
			events.appointmentCancelled(locked.appointment(), locked.transaction(), userId);
		}
		return locked.appointment();
	}

	/**
	 * UC-TX-10: a party reports the other absent from
	 * {@code appointment.noshow_grace_minutes} after a CONFIRMED meeting.
	 */
	public Appointment reportNoShow(UUID userId, UUID appointmentId) {
		Locked locked = lock(userId, appointmentId);
		Transaction transaction = locked.transaction();
		locked.appointment()
			.reportNoShow(userId, transaction.counterpartOf(userId), transitions.now(), transitions.timings());
		events.noShowReported(locked.appointment());
		return locked.appointment();
	}

	/**
	 * The reported party contests: the appointment is DISPUTED and the transaction is
	 * held until Moderation decides (TX-W3).
	 */
	public Appointment contestNoShow(UUID userId, UUID appointmentId) {
		Locked locked = lock(userId, appointmentId);
		Instant now = transitions.now();
		locked.appointment().contestNoShow(userId, now);
		Transaction transaction = locked.transaction();
		if (transaction.getStatus() == TransactionStatus.ACCEPTED && !transaction.isOnHold()) {
			transitions.record(transaction, transaction.hold(Actor.user(userId), NO_SHOW_CONTESTED, now), null);
		}
		return locked.appointment();
	}

	private Locked lock(UUID userId, UUID appointmentId) {
		Appointment unlocked = appointments.findById(appointmentId).orElseThrow(AppointmentService::notFound);
		Transaction transaction;
		try {
			transaction = transitions.lockForParty(unlocked.getTransactionId(), userId, null);
		}
		catch (ResourceNotFoundException ex) {
			throw notFound();
		}
		Appointment appointment = appointments.findLockedById(appointmentId).orElseThrow(AppointmentService::notFound);
		return new Locked(transaction, appointment);
	}

	private static void requireAccepted(Transaction transaction) {
		if (transaction.getStatus() != TransactionStatus.ACCEPTED) {
			throw new ConflictException(ErrorCodes.TRANSACTION_NOT_ACCEPTED,
					"Meetings are arranged for an accepted transaction.");
		}
	}

	private static ResourceNotFoundException notFound() {
		return new ResourceNotFoundException(ErrorCodes.APPOINTMENT_NOT_FOUND, "Appointment not found.");
	}

	private record Locked(Transaction transaction, Appointment appointment) {

	}

}

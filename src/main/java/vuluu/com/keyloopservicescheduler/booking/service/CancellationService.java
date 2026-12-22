package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import vuluu.com.keyloopservicescheduler.booking.web.dto.AppointmentResponse;
import vuluu.com.keyloopservicescheduler.common.config.TransactionConfig;
import vuluu.com.keyloopservicescheduler.common.error.BusinessException;
import vuluu.com.keyloopservicescheduler.common.error.ErrorCode;
import vuluu.com.keyloopservicescheduler.common.error.Resource;
import vuluu.com.keyloopservicescheduler.domain.Appointment;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.AppointmentStatus;

/**
 * Cancel, flow F3 (OQ-19, T4.1, D4-1, D4-2; steps in docs/architecture/flows/f3-cancel.md).
 *
 * <p>One READ COMMITTED transaction: lock the appointment row (PESSIMISTIC_WRITE), then check in this order:
 * unknown -> 404; already CANCELLED -> 409; {@code now >= startAt} -> 422; else CONFIRMED -> CANCELLED with
 * {@code cancelled_at = now}. Cancelled-and-started answers 409, because CANCELLED is final (D4-1). A concurrent
 * second cancel waits on the row lock, then sees CANCELLED. The slot is freed by the partial exclusion constraints
 * ({@code WHERE status = 'CONFIRMED'}); nothing else is written.
 *
 * <p>Every call ends with exactly one log line (D5-3): cancelled, refused with its code, or failed (500/503, D5-11).
 */
@Service
@RequiredArgsConstructor
public class CancellationService {

  private final AppointmentRepository appointments;
  private final BookingRules rules;
  private final AppointmentMapper mapper;
  private final BookingAttemptListener listener;
  private final BookingTelemetry telemetry;
  @Qualifier(TransactionConfig.READ_COMMITTED)
  private final TransactionTemplate writeTx;

  public AppointmentResponse cancel(long appointmentId) {
    AppointmentResponse cancelled;
    try {
      cancelled = cancelInTransaction(appointmentId);
    } catch (BusinessException e) {
      telemetry.cancelRefused(appointmentId, e.code());
      throw e;
    } catch (RuntimeException e) {
      telemetry.cancelRefused(appointmentId, ErrorCode.forUnexpected(e));
      throw e;
    }
    telemetry.cancelled(appointmentId);
    return cancelled;
  }

  private AppointmentResponse cancelInTransaction(long appointmentId) {
    return writeTx.execute(status -> {
      // F3.3 lock the row (D4-1); 404 if unknown.
      Appointment a = appointments.lockById(appointmentId)
          .orElseThrow(() -> BusinessException.notFound(Resource.APPOINTMENT, appointmentId));
      listener.afterCancelLock(appointmentId);
      // F3.4 already cancelled -> 409 (checked before "started", D4-1).
      if (a.getStatus() == AppointmentStatus.CANCELLED) {
        throw new BusinessException(ErrorCode.APPOINTMENT_ALREADY_CANCELLED, appointmentId);
      }
      // F3.5 start not in the future -> 422 (OQ-19, injected Clock).
      Instant now = rules.now();
      if (!now.isBefore(a.getStartAt())) {
        throw new BusinessException(ErrorCode.APPOINTMENT_ALREADY_STARTED, appointmentId, a.getStartAt());
      }
      // F3.6 CONFIRMED -> CANCELLED; cancelled_at matches the status (appointment_cancelled_at_matches_status).
      a.setStatus(AppointmentStatus.CANCELLED);
      // timestamptz keeps microseconds: truncate so the 200 body equals what a later GET reads back (D4-2).
      a.setCancelledAt(now.truncatedTo(ChronoUnit.MICROS));
      appointments.flush();
      return mapper.toResponse(a);
    });
  }
}

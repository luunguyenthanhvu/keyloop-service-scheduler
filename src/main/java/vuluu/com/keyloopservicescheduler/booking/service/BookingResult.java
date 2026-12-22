package vuluu.com.keyloopservicescheduler.booking.service;

import vuluu.com.keyloopservicescheduler.booking.web.dto.AppointmentResponse;

/**
 * What {@code BookingService.book(request, idempotencyKey)} returns to the controller: the appointment,
 * and whether it is a replay of an earlier request with the same Idempotency-Key (OQ-18, T6.2, D6-5). A replay is the
 * appointment as it is NOW (CANCELLED after a cancel), not a stored copy of the first 201 body.
 */
public record BookingResult(AppointmentResponse appointment, boolean replayed) {
}

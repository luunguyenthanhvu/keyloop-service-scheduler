package vuluu.com.keyloopservicescheduler.booking;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/** Response of the single-slot availability check (OQ-7 NICE-1). Not a reservation. */
public record AvailabilityDetails(
    boolean available,
    List<ReasonCode> reasons,
    Instant startTime,
    Instant endTime,
    LocalDateTime localStartTime,
    LocalDateTime localEndTime,
    String timeZone,
    int freeQualifiedTechnicians,
    int freeBays,
    Long conflictingAppointmentId) {
}

package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

  /**
   * CONFIRMED appointments of the vehicle overlapping {@code [startAt, endAt)}, oldest first; same rule as
   * {@code appointment_vehicle_no_overlap} (OQ-20, P-2).
   */
  @Query("""
      select a.id from Appointment a
      where a.vehicle.id = :vehicleId
        and a.status = vuluu.com.keyloopservicescheduler.domain.AppointmentStatus.CONFIRMED
        and a.startAt < :endAt and a.endAt > :startAt
      order by a.id""")
  List<Long> findOverlappingIdsForVehicle(
      @Param("vehicleId") long vehicleId,
      @Param("startAt") Instant startAt,
      @Param("endAt") Instant endAt);

  /** One appointment with everything the response needs, in one query. */
  @Query("""
      select a from Appointment a
      join fetch a.dealership join fetch a.serviceType join fetch a.vehicle
      join fetch a.customer join fetch a.technician join fetch a.serviceBay
      where a.id = :id""")
  Optional<Appointment> findDetailedById(@Param("id") long id);

  /**
   * Day load for the slot engine (OQ-7, T4.2): CONFIRMED appointments of the vehicle overlapping {@code [from, to)};
   * same rule as {@link #findOverlappingIdsForVehicle} (OQ-20, P-2).
   */
  @Query("""
      select new vuluu.com.keyloopservicescheduler.domain.BusyTime(a.vehicle.id, a.startAt, a.endAt)
      from Appointment a
      where a.vehicle.id = :vehicleId
        and a.status = vuluu.com.keyloopservicescheduler.domain.AppointmentStatus.CONFIRMED
        and a.startAt < :to and a.endAt > :from
      order by a.startAt""")
  List<BusyTime> findVehicleBusyTimes(
      @Param("vehicleId") long vehicleId,
      @Param("from") Instant from,
      @Param("to") Instant to);

  /**
   * Locks the appointment row for the rest of the cancel transaction (T4.1, D4-1, PESSIMISTIC_WRITE). A second
   * concurrent cancel waits here, then sees CANCELLED and gets 409, so two cancels never both return 200.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from Appointment a where a.id = :id")
  Optional<Appointment> lockById(@Param("id") long id);
}

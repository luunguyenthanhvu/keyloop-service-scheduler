package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ServiceBayRepository extends JpaRepository<ServiceBay, Long> {

  /**
   * Bays of the dealership whose type equals the required type (OQ-10), with no CONFIRMED appointment overlapping
   * {@code [startAt, endAt)}; same rule as {@code appointment_bay_no_overlap} (P-2, OQ-2). Ordered by id (OQ-8).
   */
  @Query("""
      select b.id from ServiceBay b
      where b.dealership.id = :dealershipId and b.bayType = :bayType
        and not exists (
          select 1 from Appointment a
          where a.serviceBay = b
            and a.status = vuluu.com.keyloopservicescheduler.domain.AppointmentStatus.CONFIRMED
            and a.startAt < :endAt and a.endAt > :startAt)
      order by b.id""")
  List<Long> findFreeIds(
      @Param("dealershipId") long dealershipId,
      @Param("bayType") BayType bayType,
      @Param("startAt") Instant startAt,
      @Param("endAt") Instant endAt);

  /**
   * Locks the bay row for the rest of the transaction (D3-3, PESSIMISTIC_WRITE). Taken before the appointment insert so
   * conflicting inserts queue here instead of deadlocking inside the {@code appointment_bay_no_overlap} check. Only
   * reduces contention; the exclusion constraint stays the correctness guard (OQ-17).
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select b from ServiceBay b where b.id = :id")
  Optional<ServiceBay> lockById(@Param("id") long id);
}

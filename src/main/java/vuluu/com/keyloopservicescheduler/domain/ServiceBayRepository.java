package vuluu.com.keyloopservicescheduler.domain;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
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
}

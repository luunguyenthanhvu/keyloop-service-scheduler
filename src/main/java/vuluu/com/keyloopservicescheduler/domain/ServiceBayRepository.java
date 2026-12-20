package vuluu.com.keyloopservicescheduler.domain;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ServiceBayRepository extends JpaRepository<ServiceBay, Long> {

  /**
   * Bays of the dealership with the required type and no CONFIRMED appointment overlapping
   * [startAt, endAt). Same predicate as appointment_bay_no_overlap. Ordered by id (OQ-8).
   */
  @Query(
      nativeQuery = true,
      value = """
          SELECT b.id
          FROM service_bay b
          WHERE b.dealership_id = :dealershipId
            AND b.bay_type = :bayType
            AND NOT EXISTS (
              SELECT 1 FROM appointment a
              WHERE a.service_bay_id = b.id
                AND a.status = 'CONFIRMED'
                AND tstzrange(a.start_at, a.end_at, '[)')
                    && tstzrange(CAST(:startAt AS timestamptz), CAST(:endAt AS timestamptz), '[)'))
          ORDER BY b.id
          """)
  List<Long> findFreeIds(
      @Param("dealershipId") long dealershipId,
      @Param("bayType") String bayType,
      @Param("startAt") Instant startAt,
      @Param("endAt") Instant endAt);

  List<ServiceBay> findByDealershipIdOrderById(long dealershipId);
}

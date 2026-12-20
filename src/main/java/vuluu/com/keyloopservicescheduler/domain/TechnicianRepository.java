package vuluu.com.keyloopservicescheduler.domain;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TechnicianRepository extends JpaRepository<Technician, Long> {

  /**
   * Technicians of the dealership who hold the skill and have no CONFIRMED appointment
   * overlapping [startAt, endAt). Uses exactly the same overlap predicate as the
   * appointment_technician_no_overlap exclusion constraint. Ordered by id (OQ-8).
   */
  @Query(
      nativeQuery = true,
      value = """
          SELECT t.id
          FROM technician t
          JOIN technician_skill ts ON ts.technician_id = t.id AND ts.skill_id = :skillId
          WHERE t.dealership_id = :dealershipId
            AND NOT EXISTS (
              SELECT 1 FROM appointment a
              WHERE a.technician_id = t.id
                AND a.status = 'CONFIRMED'
                AND tstzrange(a.start_at, a.end_at, '[)')
                    && tstzrange(CAST(:startAt AS timestamptz), CAST(:endAt AS timestamptz), '[)'))
          ORDER BY t.id
          """)
  List<Long> findFreeQualifiedIds(
      @Param("dealershipId") long dealershipId,
      @Param("skillId") long skillId,
      @Param("startAt") Instant startAt,
      @Param("endAt") Instant endAt);

  @EntityGraph(attributePaths = "skills")
  List<Technician> findByDealershipIdOrderById(long dealershipId);
}

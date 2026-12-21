package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TechnicianRepository extends JpaRepository<Technician, Long> {

  /**
   * Technicians of the dealership holding the skill, with no CONFIRMED appointment overlapping {@code [startAt, endAt)}
   * (REQ-2.3..2.5, OQ-9, OQ-11 provisional). JPQL overlap {@code startAt < :endAt AND endAt > :startAt} is the
   * half-open {@code [)} overlap of {@code appointment_technician_no_overlap} (P-2, OQ-2). Ordered by id (OQ-8).
   */
  @Query("""
      select t.id from Technician t join t.skills s
      where t.dealership.id = :dealershipId and s.id = :skillId
        and not exists (
          select 1 from Appointment a
          where a.technician = t
            and a.status = vuluu.com.keyloopservicescheduler.domain.AppointmentStatus.CONFIRMED
            and a.startAt < :endAt and a.endAt > :startAt)
      order by t.id""")
  List<Long> findFreeQualifiedIds(
      @Param("dealershipId") long dealershipId,
      @Param("skillId") long skillId,
      @Param("startAt") Instant startAt,
      @Param("endAt") Instant endAt);

  /**
   * Locks the technician row for the rest of the transaction (D3-3, PESSIMISTIC_WRITE). Taken before the appointment
   * insert so conflicting inserts queue here instead of deadlocking inside the {@code
   * appointment_technician_no_overlap} check. Only reduces contention; the exclusion constraint stays the correctness
   * guard (OQ-17).
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from Technician t where t.id = :id")
  Optional<Technician> lockById(@Param("id") long id);
}

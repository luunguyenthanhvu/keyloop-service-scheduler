package vuluu.com.keyloopservicescheduler.domain;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TechnicianShiftRepository extends JpaRepository<TechnicianShift, Long> {

  /**
   * Every shift interval of every technician of the dealership, in one query (D6-2: at most one extra query per
   * path, never one per technician). Technicians without a row do not appear: they work the opening hours (D6-1).
   */
  @Query("""
      select new vuluu.com.keyloopservicescheduler.domain.ShiftTime(s.technician.id, s.dayOfWeek, s.starts, s.ends)
      from TechnicianShift s
      where s.technician.dealership.id = :dealershipId
      order by s.technician.id, s.dayOfWeek, s.starts""")
  List<ShiftTime> findShiftTimes(@Param("dealershipId") long dealershipId);
}

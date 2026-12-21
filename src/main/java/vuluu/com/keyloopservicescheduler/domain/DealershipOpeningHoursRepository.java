package vuluu.com.keyloopservicescheduler.domain;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DealershipOpeningHoursRepository extends JpaRepository<DealershipOpeningHours, Long> {

  /** All weekly intervals of one dealership (at most a few rows per day, OQ-3). */
  List<DealershipOpeningHours> findByDealershipId(long dealershipId);
}

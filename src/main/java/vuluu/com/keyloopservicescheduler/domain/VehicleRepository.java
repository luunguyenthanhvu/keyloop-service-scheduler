package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VehicleRepository extends JpaRepository<Vehicle, Long> {
  /**
   * Locks the vehicle row for the rest of the transaction (D3-3, PESSIMISTIC_WRITE). Taken before the appointment
   * insert so conflicting inserts queue here instead of deadlocking inside the {@code appointment_vehicle_no_overlap}
   * check. Only reduces contention; the exclusion constraint stays the correctness guard (OQ-17).
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select v from Vehicle v where v.id = :id")
  Optional<Vehicle> lockById(@Param("id") long id);
}

package vuluu.com.keyloopservicescheduler.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

  /**
   * Ids of CONFIRMED appointments of the vehicle that overlap [startAt, endAt), oldest first.
   * Same predicate as appointment_vehicle_no_overlap (OQ-20).
   */
  @Query(
      nativeQuery = true,
      value = """
          SELECT a.id
          FROM appointment a
          WHERE a.vehicle_id = :vehicleId
            AND a.status = 'CONFIRMED'
            AND tstzrange(a.start_at, a.end_at, '[)')
                && tstzrange(CAST(:startAt AS timestamptz), CAST(:endAt AS timestamptz), '[)')
          ORDER BY a.id
          """)
  List<Long> findOverlappingIdsForVehicle(
      @Param("vehicleId") long vehicleId,
      @Param("startAt") Instant startAt,
      @Param("endAt") Instant endAt);

  @EntityGraph(attributePaths = {
      "dealership", "customer", "vehicle", "serviceType", "technician", "serviceBay"})
  @Query("select a from Appointment a where a.id = :id")
  Optional<Appointment> findDetailedById(@Param("id") long id);
}

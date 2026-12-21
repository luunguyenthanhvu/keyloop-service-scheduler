package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A booking of one technician and one bay for {@code [startAt, endAt)} (OQ-2, OQ-12). {@code endAt} and
 * {@code customer} are snapshots taken at booking time (OQ-4, OQ-14). Overlaps are rejected by the database
 * (exclusion constraints {@code appointment_*_no_overlap}, OQ-17, OQ-20).
 *
 * <p>The database also checks that technician and bay belong to {@code dealership} (composite foreign keys); JPA maps
 * them as plain many-to-one associations on their primary keys.
 */
@Entity
@Table(name = "appointment")
@Getter
@Setter
@NoArgsConstructor
public class Appointment {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "dealership_id", nullable = false)
  private Dealership dealership;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "service_type_id", nullable = false)
  private ServiceType serviceType;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "vehicle_id", nullable = false)
  private Vehicle vehicle;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "customer_id", nullable = false)
  private Customer customer;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "technician_id", nullable = false)
  private Technician technician;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "service_bay_id", nullable = false)
  private ServiceBay serviceBay;

  @Column(name = "start_at", nullable = false)
  private Instant startAt;

  @Column(name = "end_at", nullable = false)
  private Instant endAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private AppointmentStatus status;

  /** Set by the booking service from the injected Clock (Phase 2); the column default is only a fallback. */
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  /** Set exactly when status is CANCELLED (constraint {@code appointment_cancelled_at_matches_status}). */
  @Column(name = "cancelled_at")
  private Instant cancelledAt;
}

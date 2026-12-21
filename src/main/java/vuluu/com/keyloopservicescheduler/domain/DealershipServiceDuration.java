package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Per-dealership override of a service type's duration (OQ-4). */
@Entity
@Table(name = "dealership_service_duration")
@Getter
@Setter
@NoArgsConstructor
public class DealershipServiceDuration {

  @EmbeddedId
  private DealershipServiceDurationId id;

  @MapsId("dealershipId")
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "dealership_id")
  private Dealership dealership;

  @MapsId("serviceTypeId")
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "service_type_id")
  private ServiceType serviceType;

  @Column(name = "duration_minutes", nullable = false)
  private int durationMinutes;
}

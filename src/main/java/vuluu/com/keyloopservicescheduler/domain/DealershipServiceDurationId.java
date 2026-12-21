package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Composite key of {@link DealershipServiceDuration}. A value object, so equals/hashCode on both fields is correct. */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class DealershipServiceDurationId implements Serializable {

  @Column(name = "dealership_id", nullable = false)
  private Long dealershipId;

  @Column(name = "service_type_id", nullable = false)
  private Long serviceTypeId;
}

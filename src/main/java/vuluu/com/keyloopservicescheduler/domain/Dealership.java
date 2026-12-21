package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.ZoneId;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A workshop. Opening hours and checks are evaluated in its IANA time zone (OQ-1, OQ-3). */
@Entity
@Table(name = "dealership")
@Getter
@Setter
@NoArgsConstructor
public class Dealership {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 120)
  private String name;

  /** IANA zone id, for example {@code Europe/London}. */
  @Column(name = "time_zone", nullable = false, length = 64)
  private String timeZone;

  public ZoneId zoneId() {
    return ZoneId.of(timeZone);
  }
}

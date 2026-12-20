package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.ZoneId;

@Entity
@Table(name = "dealership")
public class Dealership {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private String name;

  /** IANA zone id. Opening hours and the start-time grid are evaluated in this zone (OQ-1). */
  @Column(name = "time_zone", nullable = false)
  private String timeZone;

  protected Dealership() {
  }

  public Long getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public ZoneId zoneId() {
    return ZoneId.of(timeZone);
  }
}

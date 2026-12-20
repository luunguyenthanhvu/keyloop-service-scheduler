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
import java.time.Duration;

@Entity
@Table(name = "service_type")
public class ServiceType {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true)
  private String code;

  @Column(nullable = false)
  private String name;

  /** Fixed standard labour time, the same at every dealership (OQ-4). */
  @Column(name = "duration_minutes", nullable = false)
  private int durationMinutes;

  /** Exactly one required skill (OQ-9). */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "required_skill_id", nullable = false)
  private Skill requiredSkill;

  /** Exact-match bay requirement (OQ-10). */
  @Enumerated(EnumType.STRING)
  @Column(name = "required_bay_type", nullable = false)
  private BayType requiredBayType;

  protected ServiceType() {
  }

  public Long getId() {
    return id;
  }

  public String getCode() {
    return code;
  }

  public String getName() {
    return name;
  }

  public int getDurationMinutes() {
    return durationMinutes;
  }

  public Duration duration() {
    return Duration.ofMinutes(durationMinutes);
  }

  public Skill getRequiredSkill() {
    return requiredSkill;
  }

  public BayType getRequiredBayType() {
    return requiredBayType;
  }
}

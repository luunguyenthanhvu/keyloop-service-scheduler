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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A job in the catalogue: default duration, one required skill, one required bay type (OQ-4, OQ-9, OQ-10). */
@Entity
@Table(name = "service_type")
@Getter
@Setter
@NoArgsConstructor
public class ServiceType {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 40)
  private String code;

  @Column(nullable = false, length = 120)
  private String name;

  /** Positive multiple of the 15-minute grid; a dealership may override it (OQ-4, OQ-5). */
  @Column(name = "default_duration_minutes", nullable = false)
  private int defaultDurationMinutes;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "required_skill_id", nullable = false)
  private Skill requiredSkill;

  @Enumerated(EnumType.STRING)
  @Column(name = "required_bay_type", nullable = false, length = 20)
  private BayType requiredBayType;
}

package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "technician")
public class Technician {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  /** Each technician belongs to exactly one dealership (OQ-12). */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "dealership_id", nullable = false)
  private Dealership dealership;

  @Column(nullable = false)
  private String name;

  /** A technician is qualified for a service type when this set contains its required skill (OQ-9). */
  @ManyToMany(fetch = FetchType.LAZY)
  @JoinTable(
      name = "technician_skill",
      joinColumns = @JoinColumn(name = "technician_id"),
      inverseJoinColumns = @JoinColumn(name = "skill_id"))
  private Set<Skill> skills = new HashSet<>();

  protected Technician() {
  }

  public Long getId() {
    return id;
  }

  public Dealership getDealership() {
    return dealership;
  }

  public String getName() {
    return name;
  }

  public Set<Skill> getSkills() {
    return skills;
  }
}

package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A vehicle; VIN unique, 17 characters, no I/O/Q (OQ-13). Owner is copied to the appointment (OQ-14). */
@Entity
@Table(name = "vehicle")
@Getter
@Setter
@NoArgsConstructor
public class Vehicle {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  /** The column is {@code char(17)} (bpchar); without CHAR here, schema validation expects varchar. */
  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(nullable = false, unique = true, length = 17)
  private String vin;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "owner_customer_id", nullable = false)
  private Customer owner;

  @Column(nullable = false, length = 60)
  private String make;

  @Column(nullable = false, length = 60)
  private String model;
}

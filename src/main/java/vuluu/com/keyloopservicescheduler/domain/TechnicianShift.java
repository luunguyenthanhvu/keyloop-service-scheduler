package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.DayOfWeek;
import java.time.LocalTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One weekly shift interval {@code [starts, ends)} of a technician, in dealership local time (OQ-11, T6.1, D6-1).
 * A technician without any row works whenever the dealership is open; with rows, a day without a row is off.
 */
@Entity
@Table(name = "technician_shift")
@Getter
@Setter
@NoArgsConstructor
public class TechnicianShift {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "technician_id", nullable = false)
  private Technician technician;

  @Convert(converter = DayOfWeekConverter.class)
  @Column(name = "day_of_week", nullable = false)
  private DayOfWeek dayOfWeek;

  @Column(nullable = false)
  private LocalTime starts;

  @Column(nullable = false)
  private LocalTime ends;
}

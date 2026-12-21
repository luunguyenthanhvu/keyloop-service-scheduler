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
 * One opening interval {@code [opens, closes)} on one weekday, in dealership local time (OQ-3). A day may have several
 * intervals (lunch break); a day without rows is closed.
 */
@Entity
@Table(name = "dealership_opening_hours")
@Getter
@Setter
@NoArgsConstructor
public class DealershipOpeningHours {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "dealership_id", nullable = false)
  private Dealership dealership;

  @Convert(converter = DayOfWeekConverter.class)
  @Column(name = "day_of_week", nullable = false)
  private DayOfWeek dayOfWeek;

  @Column(nullable = false)
  private LocalTime opens;

  @Column(nullable = false)
  private LocalTime closes;
}

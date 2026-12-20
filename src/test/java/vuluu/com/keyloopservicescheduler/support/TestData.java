package vuluu.com.keyloopservicescheduler.support;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;

/** Builds the exact reference data each test needs, so tests never depend on the demo seed. */
public class TestData {

  public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

  private static final AtomicInteger VIN_COUNTER = new AtomicInteger();
  private final JdbcTemplate jdbc;

  public TestData(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** A Monday 1 to 2 weeks ahead (inside the 90-day window, on an open day) at the given local time. */
  public static OffsetDateTime nextMondayAt(int hour, int minute) {
    LocalDate monday = LocalDate.now(ZONE).plusDays(7).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
    return ZonedDateTime.of(monday, LocalTime.of(hour, minute), ZONE).toOffsetDateTime();
  }

  public long dealership(String name) {
    return insert("INSERT INTO dealership (name, time_zone) VALUES (?, ?) RETURNING id", name, ZONE.getId());
  }

  public long skill(String code) {
    return insert("INSERT INTO skill (code, name) VALUES (?, ?) RETURNING id", code, code);
  }

  public long serviceType(String code, int minutes, long skillId, String bayType) {
    return insert("""
        INSERT INTO service_type (code, name, duration_minutes, required_skill_id, required_bay_type)
        VALUES (?, ?, ?, ?, ?) RETURNING id""", code, code, minutes, skillId, bayType);
  }

  public long bay(long dealershipId, String name, String bayType) {
    return insert("INSERT INTO service_bay (dealership_id, name, bay_type) VALUES (?, ?, ?) RETURNING id",
        dealershipId, name, bayType);
  }

  public long technician(long dealershipId, String name, long... skillIds) {
    long id = insert("INSERT INTO technician (dealership_id, name) VALUES (?, ?) RETURNING id", dealershipId, name);
    for (long skillId : skillIds) {
      jdbc.update("INSERT INTO technician_skill (technician_id, skill_id) VALUES (?, ?)", id, skillId);
    }
    return id;
  }

  public long customer(String name) {
    return insert("INSERT INTO customer (name) VALUES (?) RETURNING id", name);
  }

  /** A vehicle with a fresh valid VIN, owned by a new customer. */
  public long vehicle() {
    return vehicle(customer("Owner " + VIN_COUNTER.incrementAndGet()));
  }

  public long vehicle(long ownerId) {
    String vin = String.format("TSTVHCL%010d", VIN_COUNTER.incrementAndGet());
    return insert("INSERT INTO vehicle (vin, make, model, owner_customer_id) VALUES (?, 'Make', 'Model', ?) RETURNING id",
        vin, ownerId);
  }

  public long ownerOf(long vehicleId) {
    return jdbc.queryForObject("SELECT owner_customer_id FROM vehicle WHERE id = ?", Long.class, vehicleId);
  }

  /** Inserts a CONFIRMED appointment directly, bypassing the service (to occupy resources). */
  public long appointment(long dealershipId, long vehicleId, long serviceTypeId, long technicianId, long bayId,
      OffsetDateTime start, OffsetDateTime end) {
    return insert("""
        INSERT INTO appointment (dealership_id, customer_id, vehicle_id, service_type_id, technician_id,
                                 service_bay_id, start_at, end_at, status, created_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'CONFIRMED', now()) RETURNING id""",
        dealershipId, ownerOf(vehicleId), vehicleId, serviceTypeId, technicianId, bayId, start, end);
  }

  private long insert(String sql, Object... args) {
    return jdbc.queryForObject(sql, Long.class, args);
  }

  /** The standard small workshop used by most tests. */
  public record Workshop(long dealershipId, long generalSkill, long evSkill, long oilChange, long evCheck,
      long generalTech, long evTech, long generalBay, long evBay) {
  }

  /**
   * One dealership; OIL_CHANGE (60 min, GENERAL skill, GENERAL bay) and EV_CHECK (90 min, EV skill,
   * EV bay); one general-only technician, one general+EV technician; one GENERAL bay, one EV bay.
   */
  public Workshop workshop() {
    long dealership = dealership("Test Motors");
    long general = skill("GENERAL_SERVICE");
    long ev = skill("EV_HIGH_VOLTAGE");
    long oil = serviceType("OIL_CHANGE", 60, general, "GENERAL");
    long evCheck = serviceType("EV_CHECK", 90, ev, "EV");
    long generalTech = technician(dealership, "General Tech", general);
    long evTech = technician(dealership, "EV Tech", general, ev);
    long generalBay = bay(dealership, "Bay 1", "GENERAL");
    long evBay = bay(dealership, "EV Bay", "EV");
    return new Workshop(dealership, general, ev, oil, evCheck, generalTech, evTech, generalBay, evBay);
  }
}

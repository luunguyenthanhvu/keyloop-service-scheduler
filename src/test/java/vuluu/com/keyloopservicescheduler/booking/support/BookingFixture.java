package vuluu.com.keyloopservicescheduler.booking.support;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Test data written with plain SQL (OQ-15: tests create their own data). {@link #fresh} empties every table and
 * creates the reference data; each test adds only the technicians, bays and appointments it needs.
 *
 * <p>Dealership London: Europe/London, Mon-Fri 08:00-17:00. Service types: OIL (60 min, GENERAL skill, GENERAL bay),
 * EV_CHECK (90 min, EV skill, EV bay), ANNUAL (120 min default, 150 min override in London). Vehicles 1 and 2 belong
 * to customer {@code owner1}, vehicle 3 to {@code owner2}.
 */
public final class BookingFixture {

  private final JdbcTemplate jdbc;

  public long london;
  public long generalSkill, evSkill;
  public long oil, evCheck, annual;
  public long owner1, owner2;
  public long vehicle1, vehicle2, vehicle3;

  private BookingFixture(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public static BookingFixture fresh(JdbcTemplate jdbc) {
    BookingFixture f = new BookingFixture(jdbc);
    jdbc.execute("""
        TRUNCATE idempotency_key, appointment, technician_shift, technician_skill, technician, service_bay,
                 dealership_service_duration, service_type, skill, vehicle, customer, dealership_opening_hours,
                 dealership
        RESTART IDENTITY CASCADE""");
    f.london = f.dealership("London", "Europe/London");
    f.generalSkill = f.id("INSERT INTO skill (code, name) VALUES ('GEN', 'General') RETURNING id");
    f.evSkill = f.id("INSERT INTO skill (code, name) VALUES ('EV', 'EV high voltage') RETURNING id");
    f.oil = f.serviceType("OIL", 60, f.generalSkill, "GENERAL");
    f.evCheck = f.serviceType("EV_CHECK", 90, f.evSkill, "EV");
    f.annual = f.serviceType("ANNUAL", 120, f.generalSkill, "GENERAL");
    jdbc.update("INSERT INTO dealership_service_duration (dealership_id, service_type_id, duration_minutes) "
        + "VALUES (?, ?, 150)", f.london, f.annual);
    f.owner1 = f.id("INSERT INTO customer (full_name) VALUES ('Owner One') RETURNING id");
    f.owner2 = f.id("INSERT INTO customer (full_name) VALUES ('Owner Two') RETURNING id");
    f.vehicle1 = f.id("INSERT INTO vehicle (vin, owner_customer_id, make, model) "
        + "VALUES ('WVWZZZ1JZXW000001', ?, 'VW', 'Golf') RETURNING id", f.owner1);
    f.vehicle2 = f.id("INSERT INTO vehicle (vin, owner_customer_id, make, model) "
        + "VALUES ('WVWZZZ1JZXW000002', ?, 'VW', 'Polo') RETURNING id", f.owner1);
    f.vehicle3 = f.id("INSERT INTO vehicle (vin, owner_customer_id, make, model) "
        + "VALUES ('5YJ3E1EA7KF317000', ?, 'Tesla', 'Model 3') RETURNING id", f.owner2);
    return f;
  }

  /** Another dealership, open Monday to Friday 08:00-17:00 local time. */
  public long dealership(String name, String zone) {
    long id = id("INSERT INTO dealership (name, time_zone) VALUES (?, ?) RETURNING id", name, zone);
    for (int day = 1; day <= 5; day++) {
      jdbc.update("INSERT INTO dealership_opening_hours (dealership_id, day_of_week, opens, closes) "
          + "VALUES (?, ?, '08:00', '17:00')", id, day);
    }
    return id;
  }

  /** Replaces every opening interval of the dealership; each entry is {@code {day 1..7, "HH:MM", "HH:MM"}} (OQ-3). */
  public void openingHours(long dealership, Object[]... intervals) {
    jdbc.update("DELETE FROM dealership_opening_hours WHERE dealership_id = ?", dealership);
    for (Object[] i : intervals) {
      jdbc.update("INSERT INTO dealership_opening_hours (dealership_id, day_of_week, opens, closes) "
          + "VALUES (?, ?, ?::time, ?::time)", dealership, i[0], i[1], i[2]);
    }
  }

  public static Object[] open(int day, String opens, String closes) {
    return new Object[] {day, opens, closes};
  }

  public long technician(String name, long... skills) {
    return technicianAt(london, name, skills);
  }

  public long technicianAt(long dealership, String name, long... skills) {
    long id = id("INSERT INTO technician (dealership_id, name) VALUES (?, ?) RETURNING id", dealership, name);
    for (long skill : skills) {
      jdbc.update("INSERT INTO technician_skill (technician_id, skill_id) VALUES (?, ?)", id, skill);
    }
    return id;
  }

  /**
   * Gives the technician weekly shift intervals (OQ-11, T6.1); each entry is {@code {day 1..7, "HH:MM", "HH:MM"}}, as
   * for {@link #openingHours}. A technician never given a shift works the opening hours (D6-1).
   */
  public void shifts(long technician, Object[]... intervals) {
    for (Object[] i : intervals) {
      jdbc.update("INSERT INTO technician_shift (technician_id, day_of_week, starts, ends) "
          + "VALUES (?, ?, ?::time, ?::time)", technician, i[0], i[1], i[2]);
    }
  }

  /** Another vehicle of {@code owner}; {@code vin} must be a valid 17-character VIN (OQ-13). */
  public long vehicle(String vin, long owner) {
    return id("INSERT INTO vehicle (vin, owner_customer_id, make, model) VALUES (?, ?, 'VW', 'Golf') RETURNING id",
        vin, owner);
  }

  public long bay(String name, String bayType) {
    return bayAt(london, name, bayType);
  }

  public long bayAt(long dealership, String name, String bayType) {
    return id("INSERT INTO service_bay (dealership_id, name, bay_type) VALUES (?, ?, ?) RETURNING id",
        dealership, name, bayType);
  }

  /** A CONFIRMED appointment in London written directly, as if booked earlier. */
  public long confirmed(long technician, long bay, long vehicle, String start, String end) {
    return confirmedAt(london, technician, bay, vehicle, start, end);
  }

  /** A CONFIRMED appointment at the given dealership (technician and bay must belong to it, OQ-12 composite FK). */
  public long confirmedAt(long dealership, long technician, long bay, long vehicle, String start, String end) {
    return appointment(dealership, technician, bay, vehicle, start, end, "CONFIRMED", null);
  }

  public long cancelled(long technician, long bay, long vehicle, String start, String end) {
    return appointment(london, technician, bay, vehicle, start, end, "CANCELLED",
        Timestamp.from(FixedClockTestConfig.NOW));
  }

  public String statusOf(long appointment) {
    return jdbc.queryForObject("SELECT status FROM appointment WHERE id = ?", String.class, appointment);
  }

  public long appointmentCount() {
    return jdbc.queryForObject("SELECT count(*) FROM appointment", Long.class);
  }

  private long appointment(long dealership, long technician, long bay, long vehicle, String start, String end,
      String status, Timestamp cancelledAt) {
    long customer = jdbc.queryForObject("SELECT owner_customer_id FROM vehicle WHERE id = ?", Long.class, vehicle);
    return id("""
        INSERT INTO appointment (dealership_id, service_type_id, vehicle_id, customer_id, technician_id,
                                 service_bay_id, start_at, end_at, status, cancelled_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""",
        dealership, oil, vehicle, customer, technician, bay, ts(start), ts(end), status, cancelledAt);
  }

  private long serviceType(String code, int minutes, long skill, String bayType) {
    return id("INSERT INTO service_type (code, name, default_duration_minutes, required_skill_id, required_bay_type) "
        + "VALUES (?, ?, ?, ?, ?) RETURNING id", code, code, minutes, skill, bayType);
  }

  private long id(String sql, Object... args) {
    return jdbc.queryForObject(sql, Long.class, args);
  }

  private static Timestamp ts(String isoInstant) {
    return Timestamp.from(Instant.parse(isoInstant));
  }
}

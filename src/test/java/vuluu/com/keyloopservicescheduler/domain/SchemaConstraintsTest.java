package vuluu.com.keyloopservicescheduler.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.Timestamp;
import java.time.Instant;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import vuluu.com.keyloopservicescheduler.AbstractIntegrationTest;

/**
 * Database rule tests (Phase 1, T1.4): the constraints in V1__schema.sql, exercised with plain SQL.
 *
 * <p>Failures are asserted on SQLSTATE and on the constraint name read from
 * {@link PSQLException#getServerErrorMessage()}, the same source the retry logic will use (OQ-8). Message text is never
 * parsed.
 */
class SchemaConstraintsTest extends AbstractIntegrationTest {

  private static final String EXCLUSION_VIOLATION = "23P01";
  private static final String CHECK_VIOLATION = "23514";
  private static final String FOREIGN_KEY_VIOLATION = "23503";

  @Autowired
  JdbcTemplate jdbc;

  /** Fixture ids, recreated before each test. Dealership A has two of each resource; B has one of each. */
  long dealershipA, dealershipB, serviceType, customer;
  long techA1, techA2, techB1, bayA1, bayA2, bayB1, vehicle1, vehicle2, vehicle3;

  @BeforeEach
  void createFixture() {
    jdbc.execute("""
        TRUNCATE idempotency_key, appointment, technician_shift, technician_skill, technician, service_bay,
                 dealership_service_duration, service_type, skill, vehicle, customer, dealership_opening_hours,
                 dealership
        RESTART IDENTITY CASCADE""");
    dealershipA = id("INSERT INTO dealership (name, time_zone) VALUES ('A', 'Europe/London') RETURNING id");
    dealershipB = id("INSERT INTO dealership (name, time_zone) VALUES ('B', 'Asia/Ho_Chi_Minh') RETURNING id");
    long skill = id("INSERT INTO skill (code, name) VALUES ('GEN', 'General') RETURNING id");
    serviceType = id("""
        INSERT INTO service_type (code, name, default_duration_minutes, required_skill_id, required_bay_type)
        VALUES ('OIL', 'Oil change', 60, ?, 'GENERAL') RETURNING id""", skill);
    techA1 = id("INSERT INTO technician (dealership_id, name) VALUES (?, 'A1') RETURNING id", dealershipA);
    techA2 = id("INSERT INTO technician (dealership_id, name) VALUES (?, 'A2') RETURNING id", dealershipA);
    techB1 = id("INSERT INTO technician (dealership_id, name) VALUES (?, 'B1') RETURNING id", dealershipB);
    bayA1 = id("INSERT INTO service_bay (dealership_id, name, bay_type) VALUES (?, 'A1', 'GENERAL') RETURNING id",
        dealershipA);
    bayA2 = id("INSERT INTO service_bay (dealership_id, name, bay_type) VALUES (?, 'A2', 'GENERAL') RETURNING id",
        dealershipA);
    bayB1 = id("INSERT INTO service_bay (dealership_id, name, bay_type) VALUES (?, 'B1', 'GENERAL') RETURNING id",
        dealershipB);
    customer = id("INSERT INTO customer (full_name) VALUES ('Test Customer') RETURNING id");
    vehicle1 = vehicle("WVWZZZ1JZXW000001");
    vehicle2 = vehicle("WVWZZZ1JZXW000002");
    vehicle3 = vehicle("WVWZZZ1JZXW000003");
  }

  // -------------------------------------------------------------------------------------------------
  // Exclusion constraints: no double booking (REQ-2.8, OQ-2, OQ-17, OQ-20)
  // -------------------------------------------------------------------------------------------------

  @Nested
  @DisplayName("Overlap rules (REQ-2.8, OQ-2, OQ-17)")
  class Overlap {

    @Test
    @DisplayName("REQ-2.8/OQ-17: same technician, overlapping time -> 23P01 appointment_technician_no_overlap")
    void technicianOverlapRejected() {
      confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z");

      assertRejected(EXCLUSION_VIOLATION, "appointment_technician_no_overlap", () ->
          confirmed(dealershipA, techA1, bayA2, vehicle2, "2027-01-04T09:30:00Z", "2027-01-04T10:30:00Z"));
    }

    @Test
    @DisplayName("REQ-2.8/OQ-17: same bay, overlapping time -> 23P01 appointment_bay_no_overlap")
    void bayOverlapRejected() {
      confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z");

      assertRejected(EXCLUSION_VIOLATION, "appointment_bay_no_overlap", () ->
          confirmed(dealershipA, techA2, bayA1, vehicle2, "2027-01-04T09:30:00Z", "2027-01-04T10:30:00Z"));
    }

    @Test
    @DisplayName("OQ-20: same vehicle, overlapping time -> 23P01 appointment_vehicle_no_overlap")
    void vehicleOverlapRejected() {
      confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z");

      assertRejected(EXCLUSION_VIOLATION, "appointment_vehicle_no_overlap", () ->
          confirmed(dealershipA, techA2, bayA2, vehicle1, "2027-01-04T09:30:00Z", "2027-01-04T10:30:00Z"));
    }

    @Test
    @DisplayName("OQ-2: back-to-back on the same technician, bay and vehicle is accepted ([start, end))")
    void backToBackAccepted() {
      confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z");

      assertThatCode(() ->
          confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T10:00:00Z", "2027-01-04T11:00:00Z"))
          .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("OQ-2: smallest overlap the grid allows (15 min) -> 23P01 appointment_technician_no_overlap")
    void smallestOnGridOverlapRejected() {
      confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z");

      assertRejected(EXCLUSION_VIOLATION, "appointment_technician_no_overlap", () ->
          confirmed(dealershipA, techA1, bayA2, vehicle2, "2027-01-04T09:45:00Z", "2027-01-04T10:45:00Z"));
    }

    @Test
    @DisplayName("OQ-2/OQ-5: a 1-minute overlap never reaches the exclusion check; the grid check rejects it first")
    void oneMinuteOverlapRejectedByGrid() {
      confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z");

      assertRejected(CHECK_VIOLATION, "appointment_start_on_grid", () ->
          confirmed(dealershipA, techA1, bayA2, vehicle2, "2027-01-04T09:59:00Z", "2027-01-04T11:00:00Z"));
    }

    @Test
    @DisplayName("OQ-17/OQ-19: a CANCELLED appointment overlapping a CONFIRMED one is accepted")
    void cancelledOverlapAccepted() {
      confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z");

      assertThatCode(() -> insert(dealershipA, techA1, bayA1, vehicle1,
          "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z", "CANCELLED", "2027-01-01T00:00:00Z"))
          .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("OQ-19: after cancelling, the same technician, bay and vehicle can be booked for the same slot")
    void slotCanBeRebookedAfterCancel() {
      long first = confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z");
      jdbc.update("UPDATE appointment SET status = 'CANCELLED', cancelled_at = now() WHERE id = ?", first);

      assertThatCode(() ->
          confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z"))
          .doesNotThrowAnyException();
    }
  }

  // -------------------------------------------------------------------------------------------------
  // CHECK constraints and composite foreign keys
  // -------------------------------------------------------------------------------------------------

  @Nested
  @DisplayName("Row rules")
  class RowRules {

    @ParameterizedTest(name = "VIN \"{0}\" rejected")
    @ValueSource(strings = {
        "WVWZZZ1JZXW00000O", // letter O
        "WVWZZZ1JZXW00000I", // letter I
        "WVWZZZ1JZXW00000Q", // letter Q
        "wvwzzz1jzxw000009", // lower case
        "WVWZZZ1JZXW0000",   // 15 characters (char(17) pads it; the check still rejects it)
    })
    @DisplayName("OQ-13: invalid VIN -> 23514 vehicle_vin_format")
    void invalidVinRejected(String vin) {
      assertRejected(CHECK_VIOLATION, "vehicle_vin_format", () -> vehicle(vin));
    }

    @Test
    @DisplayName("OQ-4/OQ-5: service type duration off the 15-minute grid -> 23514 service_type_duration_valid")
    void serviceTypeDurationOffGridRejected() {
      long skill = id("SELECT id FROM skill LIMIT 1");
      assertRejected(CHECK_VIOLATION, "service_type_duration_valid", () -> jdbc.update("""
          INSERT INTO service_type (code, name, default_duration_minutes, required_skill_id, required_bay_type)
          VALUES ('BAD', 'Bad', 50, ?, 'GENERAL')""", skill));
    }

    @Test
    @DisplayName("OQ-4/OQ-5: override duration off the 15-minute grid -> 23514 dealership_service_duration_valid")
    void overrideDurationOffGridRejected() {
      assertRejected(CHECK_VIOLATION, "dealership_service_duration_valid", () -> jdbc.update("""
          INSERT INTO dealership_service_duration (dealership_id, service_type_id, duration_minutes)
          VALUES (?, ?, 20)""", dealershipA, serviceType));
    }

    @Test
    @DisplayName("OQ-5: start_at off the 15-minute grid -> 23514 appointment_start_on_grid")
    void startOffGridRejected() {
      assertRejected(CHECK_VIOLATION, "appointment_start_on_grid", () ->
          confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:10:00Z", "2027-01-04T10:00:00Z"));
    }

    @Test
    @DisplayName("OQ-5: end_at off the 15-minute grid -> 23514 appointment_end_on_grid")
    void endOffGridRejected() {
      assertRejected(CHECK_VIOLATION, "appointment_end_on_grid", () ->
          confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:05:00Z"));
    }

    @Test
    @DisplayName("OQ-5: start_at with fractional seconds (09:00:00.4) -> 23514 appointment_start_on_grid")
    void startWithFractionalSecondsRejected() {
      // The draft check used extract(epoch FROM x)::bigint % 900; the cast rounds 0.4 s away, so it would accept this.
      Integer withBigintCast = jdbc.queryForObject(
          "SELECT (extract(epoch FROM TIMESTAMPTZ '2027-01-04 09:00:00.4+00')::bigint % 900)::int", Integer.class);
      assertThat(withBigintCast).as("old expression rounds the fraction away").isZero();

      assertRejected(CHECK_VIOLATION, "appointment_start_on_grid", () ->
          confirmed(dealershipA, techA1, bayA1, vehicle1, "2027-01-04T09:00:00.400Z", "2027-01-04T10:00:00Z"));
    }

    @Test
    @DisplayName("OQ-16/OQ-19: CANCELLED without cancelled_at -> 23514 appointment_cancelled_at_matches_status")
    void cancelledWithoutCancelledAtRejected() {
      assertRejected(CHECK_VIOLATION, "appointment_cancelled_at_matches_status", () -> insert(dealershipA, techA1,
          bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z", "CANCELLED", null));
    }

    @Test
    @DisplayName("OQ-16/OQ-19: CONFIRMED with cancelled_at -> 23514 appointment_cancelled_at_matches_status")
    void confirmedWithCancelledAtRejected() {
      assertRejected(CHECK_VIOLATION, "appointment_cancelled_at_matches_status", () -> insert(dealershipA, techA1,
          bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z", "CONFIRMED", "2027-01-01T00:00:00Z"));
    }

    @Test
    @DisplayName("OQ-12: technician of another dealership -> 23503 appointment_technician_fk")
    void technicianOfOtherDealershipRejected() {
      assertRejected(FOREIGN_KEY_VIOLATION, "appointment_technician_fk", () ->
          confirmed(dealershipA, techB1, bayA1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z"));
    }

    @Test
    @DisplayName("OQ-12: bay of another dealership -> 23503 appointment_bay_fk")
    void bayOfOtherDealershipRejected() {
      assertRejected(FOREIGN_KEY_VIOLATION, "appointment_bay_fk", () ->
          confirmed(dealershipA, techA1, bayB1, vehicle1, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z"));
    }
  }

  @Nested
  @DisplayName("Opening hours (OQ-3)")
  class OpeningHours {

    @Test
    @DisplayName("OQ-3: two overlapping intervals on the same day -> 23P01 opening_hours_no_overlap")
    void overlappingIntervalsRejected() {
      openingHours(dealershipA, 1, "08:00", "12:00");

      assertRejected(EXCLUSION_VIOLATION, "opening_hours_no_overlap", () ->
          openingHours(dealershipA, 1, "11:00", "14:00"));
    }

    @Test
    @DisplayName("OQ-3: touching intervals, other days and other dealerships are accepted")
    void touchingAndUnrelatedIntervalsAccepted() {
      openingHours(dealershipA, 1, "08:00", "12:00");

      assertThatCode(() -> {
        openingHours(dealershipA, 1, "12:00", "13:00"); // touches the first interval
        openingHours(dealershipA, 2, "08:00", "12:00"); // other day
        openingHours(dealershipB, 1, "08:00", "12:00"); // other dealership
      }).doesNotThrowAnyException();
    }
  }

  @Nested
  @DisplayName("Technician shifts (OQ-11, T6.1, V2)")
  class Shifts {

    @Test
    @DisplayName("T6.1/D6-1: a shift that ends at or before it starts -> 23514 technician_shift_order_valid")
    void endBeforeStartRejected() {
      assertRejected(CHECK_VIOLATION, "technician_shift_order_valid", () -> shift(techA1, 1, "12:00", "08:00"));
      assertRejected(CHECK_VIOLATION, "technician_shift_order_valid", () -> shift(techA1, 1, "08:00", "08:00"));
    }

    @ParameterizedTest(name = "shift {0}-{1} rejected")
    @CsvSource({"08:10,12:00", "08:00,12:05", "08:00:30,12:00"})
    @DisplayName("T6.1/D6-1/OQ-5: a shift off the 15-minute grid -> 23514 technician_shift_on_grid")
    void offGridRejected(String starts, String ends) {
      assertRejected(CHECK_VIOLATION, "technician_shift_on_grid", () -> shift(techA1, 1, starts, ends));
    }

    @Test
    @DisplayName("T6.1/D6-1: day_of_week outside 1..7 -> 23514 technician_shift_day_valid")
    void dayOutOfRangeRejected() {
      assertRejected(CHECK_VIOLATION, "technician_shift_day_valid", () -> shift(techA1, 8, "08:00", "12:00"));
    }

    @Test
    @DisplayName("T6.1/D6-1: two overlapping shifts of one technician on one day -> 23P01 technician_shift_no_overlap")
    void overlappingShiftsRejected() {
      shift(techA1, 1, "08:00", "12:00");

      assertRejected(EXCLUSION_VIOLATION, "technician_shift_no_overlap", () -> shift(techA1, 1, "11:45", "14:00"));
    }

    @Test
    @DisplayName("T6.1/D6-1: touching shifts, other days and other technicians are accepted")
    void touchingAndUnrelatedShiftsAccepted() {
      shift(techA1, 1, "08:00", "12:00");

      assertThatCode(() -> {
        shift(techA1, 1, "12:00", "13:00"); // touches the first shift
        shift(techA1, 2, "08:00", "12:00"); // other day
        shift(techA2, 1, "08:00", "12:00"); // other technician
      }).doesNotThrowAnyException();
    }
  }

  // -------------------------------------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------------------------------------

  private void shift(long technician, int dayOfWeek, String starts, String ends) {
    jdbc.update("""
        INSERT INTO technician_shift (technician_id, day_of_week, starts, ends)
        VALUES (?, ?, ?::time, ?::time)""", technician, dayOfWeek, starts, ends);
  }

  private void assertRejected(String sqlState, String constraint, ThrowingCallable statement) {
    Throwable thrown = catchThrowable(statement);
    assertThat(thrown).as("statement should be rejected by %s", constraint).isNotNull();
    PSQLException psql = rootPsqlException(thrown);
    assertThat(psql.getSQLState()).as("SQLSTATE").isEqualTo(sqlState);
    assertThat(psql.getServerErrorMessage()).isNotNull();
    assertThat(psql.getServerErrorMessage().getConstraint()).as("constraint name").isEqualTo(constraint);
  }

  private static PSQLException rootPsqlException(Throwable thrown) {
    for (Throwable t = thrown; t != null; t = t.getCause()) {
      if (t instanceof PSQLException psql) {
        return psql;
      }
    }
    throw new AssertionError("No PSQLException in the cause chain", thrown);
  }

  private long confirmed(long dealership, long technician, long bay, long vehicle, String start, String end) {
    return insert(dealership, technician, bay, vehicle, start, end, "CONFIRMED", null);
  }

  private long insert(long dealership, long technician, long bay, long vehicle, String start, String end,
      String status, String cancelledAt) {
    return id("""
            INSERT INTO appointment (dealership_id, service_type_id, vehicle_id, customer_id, technician_id,
                                     service_bay_id, start_at, end_at, status, cancelled_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""",
        dealership, serviceType, vehicle, customer, technician, bay, ts(start), ts(end), status,
        cancelledAt == null ? null : ts(cancelledAt));
  }

  private long vehicle(String vin) {
    return id("""
        INSERT INTO vehicle (vin, owner_customer_id, make, model) VALUES (?, ?, 'Make', 'Model') RETURNING id""",
        vin, customer);
  }

  private void openingHours(long dealership, int dayOfWeek, String opens, String closes) {
    jdbc.update("""
        INSERT INTO dealership_opening_hours (dealership_id, day_of_week, opens, closes)
        VALUES (?, ?, ?::time, ?::time)""", dealership, dayOfWeek, opens, closes);
  }

  private long id(String sql, Object... args) {
    Long id = jdbc.queryForObject(sql, Long.class, args);
    assertThat(id).isNotNull();
    return id;
  }

  private static Timestamp ts(String isoInstant) {
    return Timestamp.from(Instant.parse(isoInstant));
  }
}

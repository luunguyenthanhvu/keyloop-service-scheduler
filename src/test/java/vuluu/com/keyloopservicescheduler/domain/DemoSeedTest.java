package vuluu.com.keyloopservicescheduler.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import vuluu.com.keyloopservicescheduler.AbstractIntegrationTest;

/**
 * The `demo` profile loads db/seed/V100 on top of the schema (OQ-15), and the seed contains every scenario the demo
 * relies on (T1.2). Read-only: this context has its own container, separate from the tests that create their own data.
 */
@ActiveProfiles("demo")
class DemoSeedTest extends AbstractIntegrationTest {

  private static final long LONDON = 1;
  private static final long HO_CHI_MINH = 2;

  @Autowired
  JdbcTemplate jdbc;

  @Autowired
  DealershipRepository dealerships;

  @Autowired
  VehicleRepository vehicles;

  @Test
  @DisplayName("OQ-15: Flyway applied V1-V3 (db/migration) and V100-V101 (db/seed), in version order on a fresh "
      + "database (Phase 6 added V2, V3, V101)")
  void flywayAppliedSchemaAndSeed() {
    List<String> applied = jdbc.queryForList(
        "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank", String.class);
    assertThat(applied).containsExactly("1", "2", "3", "100", "101");
  }

  @Test
  @DisplayName("OQ-11/D6-1/T6.1: S7, London's only EV technician works Mon-Fri 08:00-13:00; nobody else has a shift")
  void demoShift() {
    assertThat(jdbc.queryForList("""
        SELECT s.technician_id || ' ' || s.day_of_week || ' ' || to_char(s.starts, 'HH24:MI') || '-'
               || to_char(s.ends, 'HH24:MI')
        FROM technician_shift s ORDER BY s.technician_id, s.day_of_week""", String.class))
        .containsExactly("1 1 08:00-13:00", "1 2 08:00-13:00", "1 3 08:00-13:00", "1 4 08:00-13:00",
            "1 5 08:00-13:00");
    assertThat(jdbc.queryForObject("""
        SELECT count(*) FROM technician t JOIN technician_skill ts ON ts.technician_id = t.id
        WHERE t.dealership_id = ? AND ts.skill_id = (SELECT id FROM skill WHERE code = 'EV_HIGH_VOLTAGE')""",
        Integer.class, LONDON)).as("Alice is the only EV-qualified technician in London").isEqualTo(1);
  }

  @Test
  @DisplayName("OQ-1: two dealerships in different IANA zones, readable through JPA")
  void twoDealershipsInDifferentZones() {
    assertThat(dealerships.findAll())
        .extracting(Dealership::getTimeZone)
        .containsExactlyInAnyOrder("Europe/London", "Asia/Ho_Chi_Minh");
  }

  @Test
  @DisplayName("OQ-3: London Mon-Fri 08:00-17:00; Ho Chi Minh Mon-Sat with a lunch break; Sunday closed in both")
  void openingHoursDifferPerDealership() {
    assertThat(intervals(LONDON)).containsExactly(
        "1 08:00-17:00", "2 08:00-17:00", "3 08:00-17:00", "4 08:00-17:00", "5 08:00-17:00");
    assertThat(intervals(HO_CHI_MINH)).containsExactly(
        "1 08:00-12:00", "1 13:00-17:30", "2 08:00-12:00", "2 13:00-17:30", "3 08:00-12:00", "3 13:00-17:30",
        "4 08:00-12:00", "4 13:00-17:30", "5 08:00-12:00", "5 13:00-17:30", "6 08:00-12:00", "6 13:00-17:30");
  }

  @Test
  @DisplayName("OQ-10: service types cover all bay types GENERAL, EV, ALIGNMENT")
  void serviceTypesCoverAllBayTypes() {
    assertThat(jdbc.queryForList("SELECT DISTINCT required_bay_type FROM service_type", String.class))
        .containsExactlyInAnyOrder("GENERAL", "EV", "ALIGNMENT");
  }

  @Test
  @DisplayName("OQ-4: at least one per-dealership duration override exists")
  void durationOverrideExists() {
    Integer overrides = jdbc.queryForObject("""
        SELECT count(*) FROM dealership_service_duration d JOIN service_type s ON s.id = d.service_type_id
        WHERE d.duration_minutes <> s.default_duration_minutes""", Integer.class);
    assertThat(overrides).isPositive();
  }

  @Test
  @DisplayName("REQ-2.1: every service type is bookable in every dealership (qualified technician + compatible bay)")
  void everyServiceTypeBookableInEveryDealership() {
    List<Map<String, Object>> notBookable = jdbc.queryForList("""
        SELECT d.id AS dealership, s.code AS service_type
        FROM dealership d CROSS JOIN service_type s
        WHERE NOT EXISTS (SELECT 1 FROM technician t JOIN technician_skill ts ON ts.technician_id = t.id
                          WHERE t.dealership_id = d.id AND ts.skill_id = s.required_skill_id)
           OR NOT EXISTS (SELECT 1 FROM service_bay b
                          WHERE b.dealership_id = d.id AND b.bay_type = s.required_bay_type)""");
    assertThat(notBookable).isEmpty();
  }

  @Test
  @DisplayName("REQ-2.4: each dealership has a technician who is not qualified for the EV service")
  void unqualifiedTechnicianForEvInEachDealership() {
    assertThat(dealershipsWith("""
        SELECT DISTINCT t.dealership_id FROM technician t
        WHERE NOT EXISTS (SELECT 1 FROM technician_skill ts JOIN service_type s ON s.required_skill_id = ts.skill_id
                          WHERE ts.technician_id = t.id AND s.required_bay_type = 'EV')"""))
        .containsExactlyInAnyOrder(LONDON, HO_CHI_MINH);
  }

  @Test
  @DisplayName("OQ-10: each dealership has a bay of the wrong type for the EV service")
  void wrongTypeBayForEvInEachDealership() {
    assertThat(dealershipsWith("SELECT DISTINCT dealership_id FROM service_bay WHERE bay_type <> 'EV'"))
        .containsExactlyInAnyOrder(LONDON, HO_CHI_MINH);
  }

  @Test
  @DisplayName("REQ-2.4: London has a second EV bay, so a second EV booking can fail on the technician alone")
  void londonHasTwoEvBays() {
    Integer evBays = jdbc.queryForObject(
        "SELECT count(*) FROM service_bay WHERE dealership_id = ? AND bay_type = 'EV'", Integer.class, LONDON);
    assertThat(evBays).isEqualTo(2);
  }

  @Test
  @DisplayName("OQ-13/OQ-14: customers and vehicles are seeded; vehicles load through JPA (char(17) VIN)")
  void customersAndVehiclesSeeded() {
    assertThat(vehicles.findAll()).isNotEmpty().allSatisfy(v -> assertThat(v.getVin()).hasSize(17));
  }

  @Test
  @DisplayName("Seed: identity sequences were moved past the explicit ids, so new rows do not collide")
  void sequencesMovedPastExplicitIds() {
    for (String table : List.of("dealership", "skill", "service_type", "service_bay", "technician", "customer",
        "vehicle")) {
      Boolean ok = jdbc.queryForObject(
          "SELECT last_value >= (SELECT max(id) FROM " + table + ") FROM "
              + jdbc.queryForObject("SELECT pg_get_serial_sequence(?, 'id')", String.class, table),
          Boolean.class);
      assertThat(ok).as("sequence of %s", table).isTrue();
    }
  }

  private List<String> intervals(long dealership) {
    return jdbc.queryForList("""
        SELECT day_of_week || ' ' || to_char(opens, 'HH24:MI') || '-' || to_char(closes, 'HH24:MI')
        FROM dealership_opening_hours WHERE dealership_id = ? ORDER BY day_of_week, opens""", String.class, dealership);
  }

  private List<Long> dealershipsWith(String sql) {
    return jdbc.queryForList(sql, Long.class);
  }
}

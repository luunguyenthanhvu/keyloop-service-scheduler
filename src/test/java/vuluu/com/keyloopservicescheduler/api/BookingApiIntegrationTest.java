package vuluu.com.keyloopservicescheduler.api;

import static org.assertj.core.api.Assertions.assertThat;
import static vuluu.com.keyloopservicescheduler.support.TestData.nextMondayAt;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import vuluu.com.keyloopservicescheduler.support.AbstractIntegrationTest;
import vuluu.com.keyloopservicescheduler.support.TestData.Workshop;

/** End-to-end booking behaviour over HTTP against PostgreSQL. Test names reference REQ/OQ ids. */
class BookingApiIntegrationTest extends AbstractIntegrationTest {

  private static final String APPOINTMENTS = "/api/v1/appointments";

  private Workshop w;
  private long vehicle;

  @BeforeEach
  void setUp() {
    w = data.workshop();
    vehicle = data.vehicle();
  }

  private Map<String, Object> request(long serviceTypeId, OffsetDateTime start) {
    return request(vehicle, serviceTypeId, start);
  }

  private Map<String, Object> request(long vehicleId, long serviceTypeId, OffsetDateTime start) {
    Map<String, Object> body = new HashMap<>();
    body.put("dealershipId", w.dealershipId());
    body.put("vehicleId", vehicleId);
    body.put("serviceTypeId", serviceTypeId);
    body.put("startTime", start.toString());
    return body;
  }

  @SuppressWarnings("unchecked")
  private static List<String> reasons(ApiResponse r) {
    return (List<String>) r.get("reasons");
  }

  private static long idOf(Map<String, Object> ref) {
    return ((Number) ref.get("id")).longValue();
  }

  @Nested
  @DisplayName("Successful booking")
  class Success {

    @Test
    @DisplayName("REQ-1.1 REQ-2.1 REQ-3.1 REQ-3.4: books, assigns a qualified technician and a compatible bay, returns 201 + Location")
    void booksAppointment() {
      OffsetDateTime start = nextMondayAt(9, 0);

      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), start));

      assertThat(r.status()).isEqualTo(201);
      assertThat(r.headers().getLocation().getPath()).isEqualTo(APPOINTMENTS + "/" + r.id());
      assertThat(r.get("status")).isEqualTo("CONFIRMED");
      assertThat(idOf(r.object("technician"))).isEqualTo(w.generalTech()); // first by id (OQ-8)
      assertThat(idOf(r.object("serviceBay"))).isEqualTo(w.generalBay());
      assertThat(idOf(r.object("customer"))).isEqualTo(data.ownerOf(vehicle)); // OQ-14 snapshot
      assertThat(Instant.parse((String) r.get("startTime"))).isEqualTo(start.toInstant());
      assertThat(Instant.parse((String) r.get("endTime"))).isEqualTo(start.plusMinutes(60).toInstant()); // OQ-4
      assertThat(LocalDateTime.parse((String) r.get("localStartTime"))).isEqualTo(start.toLocalDateTime());
      assertThat(r.get("timeZone")).isEqualTo("Asia/Ho_Chi_Minh");
    }

    @Test
    @DisplayName("REQ-3.2: the appointment is persisted and can be read back")
    void persistsAppointment() {
      long id = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 0))).id();

      ApiResponse read = get(APPOINTMENTS + "/" + id);

      assertThat(read.status()).isEqualTo(200);
      assertThat(read.get("status")).isEqualTo("CONFIRMED");
      Map<String, Object> row = jdbc.queryForMap(
          "SELECT technician_id, service_bay_id, vehicle_id, customer_id FROM appointment WHERE id = ?", id);
      assertThat(((Number) row.get("technician_id")).longValue()).isEqualTo(w.generalTech());
      assertThat(((Number) row.get("service_bay_id")).longValue()).isEqualTo(w.generalBay());
      assertThat(((Number) row.get("vehicle_id")).longValue()).isEqualTo(vehicle);
    }

    @Test
    @DisplayName("OQ-2: back-to-back appointments on the same technician and bay are allowed")
    void backToBackAllowed() {
      long otherVehicle = data.vehicle();
      data.appointment(w.dealershipId(), otherVehicle, w.oilChange(), w.generalTech(), w.generalBay(),
          nextMondayAt(9, 0), nextMondayAt(10, 0));
      jdbc.update("DELETE FROM technician_skill WHERE technician_id = ?", w.evTech()); // only generalTech qualified

      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(10, 0)));

      assertThat(r.status()).isEqualTo(201);
      assertThat(idOf(r.object("technician"))).isEqualTo(w.generalTech());
    }

    @Test
    @DisplayName("OQ-8: when the first technician is busy, the next free qualified one is assigned")
    void assignsNextFreeTechnician() {
      long bay2 = data.bay(w.dealershipId(), "Bay 2", "GENERAL");
      data.appointment(w.dealershipId(), data.vehicle(), w.oilChange(), w.generalTech(), bay2,
          nextMondayAt(9, 0), nextMondayAt(10, 0));

      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 0)));

      assertThat(r.status()).isEqualTo(201);
      assertThat(idOf(r.object("technician"))).isEqualTo(w.evTech());
      assertThat(idOf(r.object("serviceBay"))).isEqualTo(w.generalBay());
    }
  }

  @Nested
  @DisplayName("Availability refusals (409)")
  class Refusals {

    @Test
    @DisplayName("REQ-2.4 REQ-3.3: only unqualified technicians are free -> 409 NO_QUALIFIED_TECHNICIAN_AVAILABLE, nothing persisted")
    void noQualifiedTechnician() {
      // EV check needs EV skill; the only EV-qualified technician is busy, the general one is free.
      data.appointment(w.dealershipId(), data.vehicle(), w.evCheck(), w.evTech(), w.generalBay(),
          nextMondayAt(9, 0), nextMondayAt(11, 0));

      ApiResponse r = post(APPOINTMENTS, request(w.evCheck(), nextMondayAt(9, 0)));

      assertThat(r.status()).isEqualTo(409);
      assertThat(r.get("code")).isEqualTo("NOT_BOOKABLE");
      assertThat(reasons(r)).containsExactly("NO_QUALIFIED_TECHNICIAN_AVAILABLE");
      assertThat(countConfirmedAppointments()).isEqualTo(1); // only the pre-existing one
    }

    @Test
    @DisplayName("REQ-2.2: technician free but no compatible bay free -> 409 NO_BAY_AVAILABLE")
    void noBay() {
      data.appointment(w.dealershipId(), data.vehicle(), w.evCheck(), w.evTech(), w.evBay(),
          nextMondayAt(9, 0), nextMondayAt(11, 0));
      jdbc.update("INSERT INTO technician_skill (technician_id, skill_id) VALUES (?, ?)", w.generalTech(), w.evSkill());

      ApiResponse r = post(APPOINTMENTS, request(w.evCheck(), nextMondayAt(9, 0)));

      assertThat(r.status()).isEqualTo(409);
      assertThat(reasons(r)).containsExactly("NO_BAY_AVAILABLE");
    }

    @Test
    @DisplayName("OQ-10: a free bay of the wrong type is never used")
    void wrongBayTypeNotUsed() {
      // The only GENERAL bay is busy; the EV bay is free but incompatible with an oil change.
      data.appointment(w.dealershipId(), data.vehicle(), w.oilChange(), w.generalTech(), w.generalBay(),
          nextMondayAt(9, 0), nextMondayAt(10, 0));

      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 0)));

      assertThat(r.status()).isEqualTo(409);
      assertThat(reasons(r)).containsExactly("NO_BAY_AVAILABLE");
    }

    @Test
    @DisplayName("REQ-2.3: bay free but every qualified technician busy -> 409 NO_QUALIFIED_TECHNICIAN_AVAILABLE")
    void noTechnician() {
      long bay2 = data.bay(w.dealershipId(), "Bay 2", "GENERAL");
      long bay3 = data.bay(w.dealershipId(), "Bay 3", "GENERAL");
      data.appointment(w.dealershipId(), data.vehicle(), w.oilChange(), w.generalTech(), bay2,
          nextMondayAt(9, 0), nextMondayAt(10, 0));
      data.appointment(w.dealershipId(), data.vehicle(), w.oilChange(), w.evTech(), bay3,
          nextMondayAt(9, 0), nextMondayAt(10, 0));

      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 0)));

      assertThat(r.status()).isEqualTo(409);
      assertThat(reasons(r)).containsExactly("NO_QUALIFIED_TECHNICIAN_AVAILABLE");
    }

    @Test
    @DisplayName("OQ-6: when both are missing, both reasons are listed")
    void bothReasons() {
      data.appointment(w.dealershipId(), data.vehicle(), w.evCheck(), w.evTech(), w.evBay(),
          nextMondayAt(9, 0), nextMondayAt(11, 0));

      ApiResponse r = post(APPOINTMENTS, request(w.evCheck(), nextMondayAt(9, 30)));

      assertThat(r.status()).isEqualTo(409);
      assertThat(reasons(r)).containsExactly("NO_QUALIFIED_TECHNICIAN_AVAILABLE", "NO_BAY_AVAILABLE");
    }

    @Test
    @DisplayName("REQ-2.5: a resource busy for only part of the duration is unavailable")
    void partialOverlap() {
      jdbc.update("DELETE FROM technician_skill WHERE technician_id = ?", w.evTech()); // one qualified tech
      long bay2 = data.bay(w.dealershipId(), "Bay 2", "GENERAL");
      // Technician busy 10:00-11:00; request 09:15 for 60 min ends at 10:15.
      data.appointment(w.dealershipId(), data.vehicle(), w.oilChange(), w.generalTech(), bay2,
          nextMondayAt(10, 0), nextMondayAt(11, 0));

      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 15)));

      assertThat(r.status()).isEqualTo(409);
      assertThat(reasons(r)).containsExactly("NO_QUALIFIED_TECHNICIAN_AVAILABLE");
    }

    @Test
    @DisplayName("OQ-20: the same vehicle cannot be in two overlapping appointments; 409 names the existing one")
    void vehicleAlreadyBooked() {
      long first = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 0))).id();

      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 30)));

      assertThat(r.status()).isEqualTo(409);
      assertThat(reasons(r)).contains("VEHICLE_ALREADY_BOOKED");
      assertThat(((Number) r.get("conflictingAppointmentId")).longValue()).isEqualTo(first);
    }
  }

  @Nested
  @DisplayName("Validation (400 / 404 / 422)")
  class Validation {

    @Test
    @DisplayName("REQ-1.2: a missing field -> 400 INVALID_REQUEST")
    void missingField() {
      Map<String, Object> body = request(w.oilChange(), nextMondayAt(9, 0));
      body.remove("vehicleId");

      ApiResponse r = post(APPOINTMENTS, body);

      assertThat(r.status()).isEqualTo(400);
      assertThat(r.get("code")).isEqualTo("INVALID_REQUEST");
      assertThat((String) r.get("detail")).contains("vehicleId");
    }

    @Test
    @DisplayName("OQ-4: the client cannot send an end time -> 400")
    void endTimeRejected() {
      Map<String, Object> body = request(w.oilChange(), nextMondayAt(9, 0));
      body.put("endTime", nextMondayAt(9, 15).toString());

      ApiResponse r = post(APPOINTMENTS, body);

      assertThat(r.status()).isEqualTo(400);
      assertThat(r.get("code")).isEqualTo("INVALID_REQUEST");
      assertThat(countConfirmedAppointments()).isZero();
    }

    @Test
    @DisplayName("OQ-1: a start time without offset is rejected -> 400")
    void startWithoutOffset() {
      Map<String, Object> body = request(w.oilChange(), nextMondayAt(9, 0));
      body.put("startTime", nextMondayAt(9, 0).toLocalDateTime().toString());

      assertThat(post(APPOINTMENTS, body).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("OQ-5: a start off the 15-minute grid -> 400 START_TIME_NOT_ON_GRID")
    void offGrid() {
      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 7)));

      assertThat(r.status()).isEqualTo(400);
      assertThat(r.get("code")).isEqualTo("START_TIME_NOT_ON_GRID");
    }

    @Test
    @DisplayName("REQ-1.3: unknown vehicle, dealership or service type -> 404")
    void unknownReferences() {
      assertThat(post(APPOINTMENTS, request(999_999L, w.oilChange(), nextMondayAt(9, 0))).status()).isEqualTo(404);
      assertThat(post(APPOINTMENTS, request(999_999L, nextMondayAt(9, 0))).status()).isEqualTo(404);
      Map<String, Object> body = request(w.oilChange(), nextMondayAt(9, 0));
      body.put("dealershipId", 999_999L);
      ApiResponse r = post(APPOINTMENTS, body);
      assertThat(r.status()).isEqualTo(404);
      assertThat(r.get("code")).isEqualTo("NOT_FOUND");
    }

    @Test
    @DisplayName("OQ-3: an appointment running past closing time -> 422 OUTSIDE_OPENING_HOURS")
    void outsideOpeningHours() {
      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(17, 30)));

      assertThat(r.status()).isEqualTo(422);
      assertThat(r.get("code")).isEqualTo("OUTSIDE_OPENING_HOURS");
    }

    @Test
    @DisplayName("OQ-21: a start in the past -> 422 START_TIME_IN_PAST")
    void inThePast() {
      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 0).minusWeeks(3)));

      assertThat(r.status()).isEqualTo(422);
      assertThat(r.get("code")).isEqualTo("START_TIME_IN_PAST");
    }

    @Test
    @DisplayName("OQ-21: a start more than 90 days ahead -> 422 START_TIME_BEYOND_HORIZON")
    void beyondHorizon() {
      ApiResponse r = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 0).plusWeeks(14)));

      assertThat(r.status()).isEqualTo(422);
      assertThat(r.get("code")).isEqualTo("START_TIME_BEYOND_HORIZON");
    }

    @Test
    @DisplayName("Unknown appointment -> 404")
    void unknownAppointment() {
      assertThat(get(APPOINTMENTS + "/424242").status()).isEqualTo(404);
    }
  }

  @Nested
  @DisplayName("Cancellation (OQ-19)")
  class Cancellation {

    @Test
    @DisplayName("Cancelling frees the slot for a new booking of the same resources")
    void cancelFreesSlot() {
      jdbc.update("DELETE FROM technician_skill WHERE technician_id = ?", w.evTech()); // one qualified tech
      long id = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 0))).id();
      long otherVehicle = data.vehicle();
      assertThat(post(APPOINTMENTS, request(otherVehicle, w.oilChange(), nextMondayAt(9, 0))).status())
          .isEqualTo(409);

      ApiResponse cancelled = post(APPOINTMENTS + "/" + id + "/cancel", null);

      assertThat(cancelled.status()).isEqualTo(200);
      assertThat(cancelled.get("status")).isEqualTo("CANCELLED");
      assertThat(cancelled.get("cancelledAt")).isNotNull();
      ApiResponse rebooked = post(APPOINTMENTS, request(otherVehicle, w.oilChange(), nextMondayAt(9, 0)));
      assertThat(rebooked.status()).isEqualTo(201);
      assertThat(idOf(rebooked.object("technician"))).isEqualTo(w.generalTech());
    }

    @Test
    @DisplayName("Cancelling twice -> 409 APPOINTMENT_ALREADY_CANCELLED")
    void cancelTwice() {
      long id = post(APPOINTMENTS, request(w.oilChange(), nextMondayAt(9, 0))).id();
      post(APPOINTMENTS + "/" + id + "/cancel", null);

      ApiResponse again = post(APPOINTMENTS + "/" + id + "/cancel", null);

      assertThat(again.status()).isEqualTo(409);
      assertThat(again.get("code")).isEqualTo("APPOINTMENT_ALREADY_CANCELLED");
    }

    @Test
    @DisplayName("Cancelling an appointment that has already started -> 422 APPOINTMENT_ALREADY_STARTED")
    void cancelStarted() {
      OffsetDateTime past = OffsetDateTime.now().minusHours(2).withMinute(0).withSecond(0).withNano(0);
      long id = data.appointment(w.dealershipId(), vehicle, w.oilChange(), w.generalTech(), w.generalBay(),
          past, past.plusHours(1));

      ApiResponse r = post(APPOINTMENTS + "/" + id + "/cancel", null);

      assertThat(r.status()).isEqualTo(422);
      assertThat(r.get("code")).isEqualTo("APPOINTMENT_ALREADY_STARTED");
    }
  }

  @Nested
  @DisplayName("Availability endpoint (OQ-7)")
  class AvailabilityEndpoint {

    private String url(OffsetDateTime start) {
      return "/api/v1/availability?dealershipId=" + w.dealershipId() + "&serviceTypeId=" + w.oilChange()
          + "&vehicleId=" + vehicle + "&startTime=" + start.toInstant();
    }

    @Test
    @DisplayName("Reports free, then not free after the slot is booked, using the same check as booking")
    void reflectsBookings() {
      jdbc.update("DELETE FROM technician_skill WHERE technician_id = ?", w.evTech());
      ApiResponse before = get(url(nextMondayAt(9, 0)));
      assertThat(before.status()).isEqualTo(200);
      assertThat(before.get("available")).isEqualTo(true);
      assertThat(before.get("freeQualifiedTechnicians")).isEqualTo(1);

      post(APPOINTMENTS, request(data.vehicle(), w.oilChange(), nextMondayAt(9, 0)));

      ApiResponse after = get(url(nextMondayAt(9, 0)));
      assertThat(after.get("available")).isEqualTo(false);
      assertThat(reasons(after)).containsExactly("NO_QUALIFIED_TECHNICIAN_AVAILABLE", "NO_BAY_AVAILABLE");
    }

    @Test
    @DisplayName("Applies the same validation as booking (off-grid -> 400)")
    void sameValidation() {
      assertThat(get(url(nextMondayAt(9, 5))).status()).isEqualTo(400);
    }
  }
}

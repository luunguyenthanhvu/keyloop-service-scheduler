package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;

/**
 * Idempotency-Key on {@code POST /api/v1/appointments} (Phase 6, T6.2, OQ-18, D6-4..D6-6) through the API on
 * PostgreSQL 16. Races with the same key are in IdempotencyConcurrencyIT. Fixed clock: now = Monday 2027-01-04T00:00Z.
 */
class IdempotencyApiIT extends AbstractApiIT {

  static final String TUE_0900 = "2027-01-05T09:00:00Z";
  static final String KEY = "golf-2027-01-05-0900";

  @Autowired
  MeterRegistry registry;

  long tech;
  long bay;

  @BeforeEach
  void resources() {
    tech = fx.technician("Tech", fx.generalSkill);
    bay = fx.bay("Bay", "GENERAL");
  }

  /** The documented canonical form (D6-4), hashed independently of RequestHash, so the format is pinned. */
  static String expectedHash(long vehicle, long serviceType, long dealership, String instant) throws Exception {
    byte[] digest = MessageDigest.getInstance("SHA-256").digest(
        (vehicle + "|" + serviceType + "|" + dealership + "|" + instant).getBytes(StandardCharsets.UTF_8));
    return HexFormat.of().formatHex(digest);
  }

  long keyRows() {
    return jdbc.queryForObject("SELECT count(*) FROM idempotency_key", Long.class);
  }

  @Test
  @DisplayName("OQ-18/T6.2: without a key, behaviour is unchanged: 201, no Idempotent-Replayed header, nothing stored")
  void noKeyUnchanged() throws Exception {
    book(fx.vehicle1, fx.oil, fx.london, TUE_0900)
        .andExpect(status().isCreated())
        .andExpect(header().doesNotExist("Idempotent-Replayed"));

    assertThat(keyRows()).isZero();
  }

  @Test
  @DisplayName("OQ-18/T6.2/D6-5: same key, same body -> the same 201 body and Location, Idempotent-Replayed: true, "
      + "exactly one appointment; the stored row holds the canonical hash and the appointment id")
  void sameKeySameBodyReplays() throws Exception {
    MockHttpServletResponse first = bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, TUE_0900)
        .andExpect(status().isCreated())
        .andExpect(header().doesNotExist("Idempotent-Replayed"))
        .andReturn().getResponse();

    MockHttpServletResponse again = bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, TUE_0900)
        .andExpect(status().isCreated())
        .andExpect(header().string("Idempotent-Replayed", "true"))
        .andReturn().getResponse();

    assertThat(again.getContentAsString()).as("same body").isEqualTo(first.getContentAsString());
    assertThat(again.getHeader("Location")).as("same Location").isEqualTo(first.getHeader("Location"));
    assertThat(fx.appointmentCount()).as("one appointment").isEqualTo(1);
    assertThat(jdbc.queryForMap("SELECT request_hash, appointment_id FROM idempotency_key WHERE key = ?", KEY))
        .containsEntry("request_hash", expectedHash(fx.vehicle1, fx.oil, fx.london, TUE_0900))
        .containsEntry("appointment_id", ((Number) JsonPath.read(first.getContentAsString(), "$.id")).longValue());
  }

  @Test
  @DisplayName("D6-4: the hash is of the canonical request: another offset for the same instant, other field order "
      + "and whitespace -> still a replay")
  void canonicalHash() throws Exception {
    bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().isCreated());

    postJsonWithKey(KEY, """
        {  "startTime" : "2027-01-05T10:00:00+01:00",
           "dealershipId": %d, "serviceTypeId": %d, "vehicleId": %d }""".formatted(fx.london, fx.oil, fx.vehicle1))
        .andExpect(status().isCreated())
        .andExpect(header().string("Idempotent-Replayed", "true"));
    assertThat(fx.appointmentCount()).isEqualTo(1);
  }

  @Test
  @DisplayName("OQ-18/T6.2/D6-5: same key, different body -> 422 IDEMPOTENCY_KEY_REUSED, nothing written")
  void sameKeyDifferentBody() throws Exception {
    bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().isCreated());

    bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, "2027-01-05T11:00:00Z")
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"))
        .andExpect(jsonPath("$.detail").value("The Idempotency-Key was already used with a different request"));

    assertThat(fx.appointmentCount()).isEqualTo(1);
    assertThat(keyRows()).isEqualTo(1);
  }

  @Test
  @DisplayName("D6-5: a refused first request (409, then 422) stores nothing, so the fixed request with the same key "
      + "-> 201, and repeating it -> replay")
  void refusedRequestStoresNothing() throws Exception {
    fx.confirmed(tech, bay, fx.vehicle2, TUE_0900, "2027-01-05T10:00:00Z");

    bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().isConflict());
    bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, "2027-01-03T09:00:00Z")
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("START_TIME_IN_PAST"));
    assertThat(keyRows()).as("nothing stored after 409 and 422").isZero();

    bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, "2027-01-05T10:00:00Z")
        .andExpect(status().isCreated())
        .andExpect(header().doesNotExist("Idempotent-Replayed"));
    bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, "2027-01-05T10:00:00Z")
        .andExpect(status().isCreated())
        .andExpect(header().string("Idempotent-Replayed", "true"));
    assertThat(fx.appointmentCount()).as("the fixture appointment + one booking").isEqualTo(2);
  }

  @ParameterizedTest(name = "key \"{0}\" -> 400")
  @ValueSource(strings = {"has space", "under_score", "dot.ted", "ünïcode",
      "a1234567890123456789012345678901234567890123456789012345678901234"})
  @DisplayName("D6-4: a malformed key (not [A-Za-z0-9-]{1,64}) -> 400 INVALID_REQUEST, key not echoed, nothing written")
  void malformedKey(String key) throws Exception {
    String body = bookWithKey(key, fx.vehicle1, fx.oil, fx.london, TUE_0900)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

    assertThat(body).doesNotContain(key);
    assertThat(fx.appointmentCount()).isZero();
    assertThat(keyRows()).isZero();
  }

  @Test
  @DisplayName("D6-5: a replay returns the appointment as it is now: CANCELLED after a cancel, still 201 + replayed")
  void replayAfterCancelShowsCurrentState() throws Exception {
    long id = idOf(bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, TUE_0900));
    cancel(id).andExpect(status().isOk());

    bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, TUE_0900)
        .andExpect(status().isCreated())
        .andExpect(header().string("Idempotent-Replayed", "true"))
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.status").value("CANCELLED"));
    assertThat(fx.appointmentCount()).isEqualTo(1);
  }

  @Nested
  @DisplayName("D6-6/D5-4: metrics")
  class Metrics {

    double outcome(String result, String reason) {
      Counter counter = registry.find("booking.outcome").tags("result", result, "reason", reason).counter();
      return counter == null ? 0 : counter.count();
    }

    @Test
    @DisplayName("D6-6: a replay counts booking.outcome{result=replayed, reason=none}, never a second confirmed; a "
        + "reused key counts rejected/IDEMPOTENCY_KEY_REUSED")
    void replayIsNotConfirmed() throws Exception {
      double confirmed = outcome("confirmed", "none");
      double replayed = outcome("replayed", "none");
      double reused = outcome("rejected", "IDEMPOTENCY_KEY_REUSED");

      bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().isCreated());
      bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().isCreated());
      bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().isCreated());
      bookWithKey(KEY, fx.vehicle2, fx.oil, fx.london, TUE_0900).andExpect(status().isUnprocessableContent());

      assertThat(outcome("confirmed", "none") - confirmed).as("confirmed once").isEqualTo(1);
      assertThat(outcome("replayed", "none") - replayed).as("two replays").isEqualTo(2);
      assertThat(outcome("rejected", "IDEMPOTENCY_KEY_REUSED") - reused).isEqualTo(1);
    }
  }
}

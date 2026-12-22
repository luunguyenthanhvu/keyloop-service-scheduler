package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.HexFormat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import vuluu.com.keyloopservicescheduler.booking.service.ResourceClash;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;
import vuluu.com.keyloopservicescheduler.booking.support.RecordingAttemptListener.Clash;

/**
 * Two requests with the same Idempotency-Key at the same time (Phase 6, T6.2, OQ-18, D6-6) on PostgreSQL 16. The
 * primary key {@code idempotency_key_pk} decides: the key row is the first write of each insert attempt (V3), so the
 * second request waits on it, then gets 23505 and replays the winner (same body) or gets 422 (different body); if the
 * first attempt rolls back, the waiting request books normally. Races are forced through the P-3 seam.
 */
class IdempotencyConcurrencyIT extends AbstractApiIT {

  static final String START = "2027-01-05T09:00:00Z";
  static final String END = "2027-01-05T10:00:00Z";
  static final String KEY = "race-key-1";

  final ExecutorService pool = Executors.newFixedThreadPool(4);

  @AfterEach
  void stopPool() {
    pool.shutdownNow();
  }

  static String hash(long vehicle, long serviceType, long dealership, String instant) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
        (vehicle + "|" + serviceType + "|" + dealership + "|" + instant).getBytes(StandardCharsets.UTF_8)));
  }

  static long idOf(MockHttpServletResponse response) throws Exception {
    return ((Number) JsonPath.read(response.getContentAsString(), "$.id")).longValue();
  }

  long vehicleAppointments(long vehicle) {
    return jdbc.queryForObject("SELECT count(*) FROM appointment WHERE vehicle_id = ? AND status = 'CONFIRMED'",
        Long.class, vehicle);
  }

  /** Commits, outside the request, what a twin request would have committed: its appointment and its key row. */
  long commitTwin(long technician, long bay, String requestHash) {
    long appointment = fx.confirmed(technician, bay, fx.vehicle1, START, END);
    jdbc.update("INSERT INTO idempotency_key (key, request_hash, appointment_id, created_at) VALUES (?, ?, ?, ?)",
        KEY, requestHash, appointment, Timestamp.from(Instant.parse("2027-01-04T00:00:00Z")));
    return appointment;
  }

  @Nested
  @DisplayName("T6.2/D6-6 forced: the twin commits the same key between this request's lookup and its insert (P-3)")
  class Forced {

    @Test
    @DisplayName("D6-6/F1.8g: same body -> 23505 on idempotency_key_pk, replay of the twin: 201, Idempotent-Replayed, "
        + "the twin's id, no second appointment, no resource conflict counted")
    void sameBodyReplaysTwin() throws Exception {
      fx.technician("Tech 1", fx.generalSkill);
      long t2 = fx.technician("Tech 2", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      long b2 = fx.bay("Bay 2", "GENERAL");
      AtomicReference<Long> twin = new AtomicReference<>();
      attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
        if (attempt == 1) {
          twin.set(commitTwin(t2, b2, hash(fx.vehicle1, fx.oil, fx.london, START)));
        }
      });

      MockHttpServletResponse r = bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse();

      assertThat(r.getStatus()).as("F1.8g replay").isEqualTo(201);
      assertThat(r.getHeader("Idempotent-Replayed")).isEqualTo("true");
      assertThat(idOf(r)).as("the twin's appointment").isEqualTo(twin.get());
      assertThat(vehicleAppointments(fx.vehicle1)).as("no second appointment").isEqualTo(1);
      assertThat(attempts.clashes()).as("a key conflict is not a resource clash").isEmpty();
      assertThat(attempts.attempts()).as("no retry after the key conflict").hasSize(1);
    }

    @Test
    @DisplayName("D6-6/F1.8g: different body -> 422 IDEMPOTENCY_KEY_REUSED, nothing written by this request")
    void differentBodyRefused() throws Exception {
      fx.technician("Tech 1", fx.generalSkill);
      long t2 = fx.technician("Tech 2", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      long b2 = fx.bay("Bay 2", "GENERAL");
      attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
        if (attempt == 1) {
          commitTwin(t2, b2, hash(fx.vehicle2, fx.oil, fx.london, START));
        }
      });

      MockHttpServletResponse r = bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse();

      assertThat(r.getStatus()).isEqualTo(422);
      assertThat((String) JsonPath.read(r.getContentAsString(), "$.code")).isEqualTo("IDEMPOTENCY_KEY_REUSED");
      assertThat(fx.appointmentCount()).as("only the twin's appointment").isEqualTo(1);
    }
  }

  @Test
  @DisplayName("T6.2/D6-6 (tech lead review): A's attempt 1 loses a technician race while B, same key and body, waits "
      + "on A's uncommitted key -> exactly one appointment, both 201 with the same id")
  void firstAttemptRollsBackWhileSecondWaits() throws Exception {
    long t1 = fx.technician("Tech 1", fx.generalSkill);
    fx.technician("Tech 2", fx.generalSkill);
    fx.technician("Tech 3", fx.generalSkill);
    fx.bay("Bay 1", "GENERAL");
    long b3 = fx.bay("Bay 3 (competitor)", "GENERAL");
    AtomicBoolean competitorDone = new AtomicBoolean();
    AtomicBoolean secondStarted = new AtomicBoolean();
    AtomicBoolean secondWasWaiting = new AtomicBoolean();
    AtomicReference<Future<MockHttpServletResponse>> second = new AtomicReference<>();

    // A's attempt 1 (before its transaction): another customer takes Tech 1, which A picked at its pre-check.
    attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
      if (competitorDone.compareAndSet(false, true)) {
        fx.confirmed(t1, b3, fx.vehicle2, START, END);
      }
    });
    // Inside A's attempt 1, its key row inserted but not committed: start B and wait until B blocks on that key.
    attempts.afterIdempotencyKeyInsertDo(attempt -> {
      if (secondStarted.compareAndSet(false, true)) {
        second.set(pool.submit(() -> bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, START)
            .andReturn().getResponse()));
        secondWasWaiting.set(awaitBlockedOnALock());
      }
    });

    MockHttpServletResponse a = bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse();
    MockHttpServletResponse b = second.get().get(30, TimeUnit.SECONDS);

    assertThat(secondWasWaiting).as("B really waited on idempotency_key_pk while A's attempt was open").isTrue();
    assertThat(attempts.clashes()).as("A's attempt 1 lost the technician race").contains(
        new Clash(1, ResourceClash.TECHNICIAN));
    assertThat(a.getStatus()).as("A: 201").isEqualTo(201);
    assertThat(b.getStatus()).as("B: 201").isEqualTo(201);
    assertThat(idOf(a)).as("same appointment").isEqualTo(idOf(b));
    // Normally B books once A's attempt 1 rolls back and A's retry replays it; the assertion does not depend on which
    // of the two then wins the key, only that exactly one of them booked and the other replayed.
    assertThat(List.of(a, b)).extracting(r -> r.getHeader("Idempotent-Replayed"))
        .as("exactly one booked, the other replayed").containsExactlyInAnyOrder("true", null);
    assertThat(vehicleAppointments(fx.vehicle1)).as("exactly one appointment for the request").isEqualTo(1);
    assertThat(jdbc.queryForObject("SELECT appointment_id FROM idempotency_key WHERE key = ?", Long.class, KEY))
        .as("the committed key has its appointment (V3 invariant)").isEqualTo(idOf(a));
  }

  @Nested
  @DisplayName("T6.2/D6-6 natural: two parallel requests, P-4 delay so both pass the lookup before either inserts")
  class Natural {

    @Test
    @DisplayName("D6-6: same key, same body -> one appointment, both 201 with the same id, exactly one replayed")
    void sameKeySameBody() throws Exception {
      fx.technician("Tech 1", fx.generalSkill);
      fx.technician("Tech 2", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      fx.bay("Bay 2", "GENERAL");

      List<MockHttpServletResponse> responses = parallel(
          () -> bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse(),
          () -> bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse());

      assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactly(201, 201);
      assertThat(idOf(responses.get(0))).isEqualTo(idOf(responses.get(1)));
      assertThat(responses).extracting(r -> r.getHeader("Idempotent-Replayed"))
          .containsExactlyInAnyOrder("true", null);
      assertThat(fx.appointmentCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("D6-6: same key, different bodies (two vehicles) -> one 201 and one 422 IDEMPOTENCY_KEY_REUSED, one "
        + "appointment")
    void sameKeyDifferentBodies() throws Exception {
      fx.technician("Tech 1", fx.generalSkill);
      fx.technician("Tech 2", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      fx.bay("Bay 2", "GENERAL");

      List<MockHttpServletResponse> responses = parallel(
          () -> bookWithKey(KEY, fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse(),
          () -> bookWithKey(KEY, fx.vehicle2, fx.oil, fx.london, START).andReturn().getResponse());

      assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(201, 422);
      assertThat(fx.appointmentCount()).isEqualTo(1);
    }

    @SafeVarargs
    private List<MockHttpServletResponse> parallel(
        java.util.concurrent.Callable<MockHttpServletResponse>... requests) throws Exception {
      // P-4: both requests pass the lookup and the pre-check, then wait, so they reach the key insert together.
      attempts.beforeInsertDo((attempt, technicianId, bayId) -> Thread.sleep(100));
      CountDownLatch go = new CountDownLatch(1);
      List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
      for (var request : requests) {
        futures.add(pool.submit(() -> {
          go.await();
          return request.call();
        }));
      }
      go.countDown();
      List<MockHttpServletResponse> responses = new ArrayList<>();
      for (Future<MockHttpServletResponse> f : futures) {
        responses.add(f.get(30, TimeUnit.SECONDS));
      }
      return responses;
    }
  }

  /**
   * Polls PostgreSQL until some backend waits for a lock that is not granted (B's key insert behind A's uncommitted
   * key), for at most 10 seconds. Uses its own pooled connection, outside A's transaction.
   */
  private boolean awaitBlockedOnALock() throws InterruptedException {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (System.nanoTime() < deadline) {
      Long waiting = jdbc.queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Long.class);
      if (waiting != null && waiting > 0) {
        return true;
      }
      Thread.sleep(20);
    }
    return false;
  }
}

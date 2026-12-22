package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;

/**
 * Two parallel cancels of the same appointment (T4.1, D4-1). The P-3 seam delays each cancel right after it has
 * locked and read the row, so the two requests really overlap: with the row lock the second waits and then sees
 * CANCELLED; without it (mutation check 2) both would read CONFIRMED and both return 200.
 */
class CancelConcurrencyIT extends AbstractApiIT {

  @Test
  @DisplayName("T4.1/D4-1: two parallel cancels -> exactly one 200 and one 409 APPOINTMENT_ALREADY_CANCELLED")
  void parallelCancels() throws Exception {
    long tech = fx.technician("Only technician", fx.generalSkill);
    long bay = fx.bay("Only bay", "GENERAL");
    long id = fx.confirmed(tech, bay, fx.vehicle1, "2027-01-05T09:00:00Z", "2027-01-05T10:00:00Z");
    attempts.cancelDelay(300);

    int threads = 2;
    CountDownLatch ready = new CountDownLatch(threads);
    CountDownLatch go = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
    try {
      for (int i = 0; i < threads; i++) {
        futures.add(pool.submit(() -> {
          ready.countDown();
          go.await();
          return cancel(id).andReturn().getResponse();
        }));
      }
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      go.countDown();

      List<Integer> statuses = new ArrayList<>();
      for (Future<MockHttpServletResponse> f : futures) {
        MockHttpServletResponse r = f.get(30, TimeUnit.SECONDS);
        statuses.add(r.getStatus());
        if (r.getStatus() == 409) {
          assertThat((String) JsonPath.read(r.getContentAsString(), "$.code"))
              .isEqualTo("APPOINTMENT_ALREADY_CANCELLED");
        }
      }
      assertThat(statuses).as("D4-1 never two 200s: %s", statuses).containsExactlyInAnyOrder(200, 409);
      assertThat(fx.statusOf(id)).isEqualTo("CANCELLED");
    } finally {
      pool.shutdownNow();
    }
  }
}

package vuluu.com.keyloopservicescheduler.common.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.FilterChain;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The request id filter on its own (OQ-24, T5.1, D5-1); the HTTP paths are in RequestIdApiIT. */
class RequestIdFilterTest {

  final RequestIdFilter filter = new RequestIdFilter();

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  @ParameterizedTest(name = "[{index}] {0}")
  @ValueSource(strings = {"3f2a9c4e-1b7d-4e8a-9c0f-2d6b1a5e7c93", "abc", "A-1", "client-123-ABC",
      "0123456789012345678901234567890123456789012345678901234567890123"})
  @DisplayName("OQ-24/T5.1: a UUID or [A-Za-z0-9-]{1,64} is kept unchanged")
  void safeIdIsKept(String id) {
    assertThat(RequestIdFilter.resolve(id)).isEqualTo(id);
  }

  @ParameterizedTest(name = "[{index}] {0}")
  @ValueSource(strings = {"abc\r\nfake-line", "abc\nINFO forged", "has space", "%0Ainjected", "caf\u00e9",
      "\u0661\u0662\u0663", "a_b", "a.b", "{\"json\":1}", "",
      "01234567890123456789012345678901234567890123456789012345678901234"})
  @DisplayName("OQ-24/T5.1: CR/LF, %0A, spaces, unicode, other symbols, empty or 65 chars -> a new UUID, never echoed")
  void unsafeIdIsReplaced(String id) {
    String resolved = RequestIdFilter.resolve(id);
    assertThat(resolved).isNotEqualTo(id);
    assertThat(UUID.fromString(resolved).toString()).isEqualTo(resolved);
  }

  @Test
  @DisplayName("OQ-24/T5.1: a missing header -> a generated UUID")
  void missingIdIsGenerated() {
    String resolved = RequestIdFilter.resolve(null);
    assertThat(UUID.fromString(resolved).toString()).isEqualTo(resolved);
    assertThat(RequestIdFilter.resolve(null)).isNotEqualTo(resolved);
  }

  @Test
  @DisplayName("D5-1: the id is in the MDC while the chain runs, in the response header, and removed afterwards")
  void mdcDuringChainAndHeader() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/x");
    request.addHeader(RequestIdFilter.HEADER, "client-1");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicReference<String> seen = new AtomicReference<>();

    filter.doFilter(request, response, (req, res) -> seen.set(MDC.get(RequestIdFilter.MDC_KEY)));

    assertThat(seen.get()).isEqualTo("client-1");
    assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo("client-1");
    assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
  }

  @Test
  @DisplayName("D5-1: when the chain throws, the MDC is still removed and the header is still set")
  void mdcRemovedWhenChainThrows() {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/x");
    MockHttpServletResponse response = new MockHttpServletResponse();
    FilterChain failing = (req, res) -> {
      throw new IllegalStateException("boom");
    };

    assertThatThrownBy(() -> filter.doFilter(request, response, failing)).isInstanceOf(IllegalStateException.class);

    assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
    assertThat(response.getHeader(RequestIdFilter.HEADER)).isNotBlank();
  }

  @Test
  @DisplayName("D5-1: an id left by a previous request on the same thread is replaced, not reused")
  void staleMdcIsReplaced() throws Exception {
    MDC.put(RequestIdFilter.MDC_KEY, "stale");
    AtomicReference<String> seen = new AtomicReference<>();

    filter.doFilter(new MockHttpServletRequest("GET", "/x"), new MockHttpServletResponse(),
        (req, res) -> seen.set(MDC.get(RequestIdFilter.MDC_KEY)));

    assertThat(seen.get()).isNotEqualTo("stale");
  }
}

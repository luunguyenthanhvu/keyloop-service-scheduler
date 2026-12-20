package vuluu.com.keyloopservicescheduler.observability;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RequestIdFilterTest {

  @Test
  void keepsASafeIncomingId() {
    assertThat(RequestIdFilter.resolve("demo-request-42")).isEqualTo("demo-request-42");
    assertThat(RequestIdFilter.resolve("3f2a6c1e-8d4b-4f0a-9e7d-2b1c5a6d7e8f")).isEqualTo("3f2a6c1e-8d4b-4f0a-9e7d-2b1c5a6d7e8f");
  }

  @Test
  void replacesUnsafeOrMissingIds() {
    assertThat(RequestIdFilter.resolve("abc\r\nFAKE LOG LINE")).doesNotContain("FAKE").hasSize(36);
    assertThat(RequestIdFilter.resolve("a".repeat(65))).hasSize(36);
    assertThat(RequestIdFilter.resolve("")).hasSize(36);
    assertThat(RequestIdFilter.resolve(null)).hasSize(36);
  }
}

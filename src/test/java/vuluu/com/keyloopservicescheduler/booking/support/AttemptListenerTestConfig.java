package vuluu.com.keyloopservicescheduler.booking.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import vuluu.com.keyloopservicescheduler.booking.service.BookingAttemptListener;

/**
 * Replaces the production no-op {@link BookingAttemptListener} with {@link RecordingAttemptListener} (P-3). Imported
 * by {@link AbstractApiIT}, so every API test shares one cached context.
 */
@TestConfiguration(proxyBeanMethods = false)
public class AttemptListenerTestConfig {

  @Bean
  @Primary
  RecordingAttemptListener recordingAttemptListener() {
    return new RecordingAttemptListener();
  }
}

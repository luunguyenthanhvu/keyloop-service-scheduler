package vuluu.com.keyloopservicescheduler;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Base class for integration tests: full application context on a real PostgreSQL 16 container.
 * Tests create their own data (OQ-15).
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
public abstract class AbstractIntegrationTest {
}

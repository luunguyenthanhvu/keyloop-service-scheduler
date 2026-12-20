package vuluu.com.keyloopservicescheduler.support;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base class for integration tests against a real PostgreSQL 16 (OQ-25: no H2, because the
 * exclusion constraints are PostgreSQL features).
 *
 * <p>By default a Testcontainers PostgreSQL is started (needs Docker). Set TEST_DB_URL (plus
 * TEST_DB_USER / TEST_DB_PASSWORD) to run against an existing database instead.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

  private static final String POSTGRES_IMAGE = "postgres:16-alpine";
  private static PostgreSQLContainer postgres;

  @Autowired
  protected JdbcTemplate jdbc;

  @Autowired
  private Environment environment;

  protected TestData data;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    String externalUrl = System.getenv("TEST_DB_URL");
    if (externalUrl != null && !externalUrl.isBlank()) {
      registry.add("spring.datasource.url", () -> externalUrl);
      registry.add("spring.datasource.username", () -> envOr("TEST_DB_USER", "postgres"));
      registry.add("spring.datasource.password", () -> envOr("TEST_DB_PASSWORD", ""));
      return;
    }
    synchronized (AbstractIntegrationTest.class) {
      if (postgres == null) {
        postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
        postgres.start();
      }
    }
    registry.add("spring.datasource.url", postgres::getJdbcUrl);
    registry.add("spring.datasource.username", postgres::getUsername);
    registry.add("spring.datasource.password", postgres::getPassword);
  }

  private static String envOr(String name, String fallback) {
    String value = System.getenv(name);
    return value == null ? fallback : value;
  }

  @BeforeEach
  void resetDatabase() {
    jdbc.execute("""
        TRUNCATE appointment, technician_skill, technician, service_bay, vehicle, customer,
                 service_type, skill, dealership RESTART IDENTITY CASCADE""");
    data = new TestData(jdbc);
  }

  // ---- HTTP helpers: plain RestClient against the running server, errors are not thrown ----

  public record ApiResponse(int status, Map<String, Object> body, HttpHeaders headers) {

    public Object get(String field) {
      return body == null ? null : body.get(field);
    }

    public long id() {
      return ((Number) body.get("id")).longValue();
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> object(String field) {
      return (Map<String, Object>) body.get(field);
    }
  }

  private static final ParameterizedTypeReference<Map<String, Object>> MAP =
      new ParameterizedTypeReference<>() { };

  protected RestClient http() {
    return RestClient.builder()
        .baseUrl("http://localhost:" + environment.getProperty("local.server.port"))
        .build();
  }

  protected ApiResponse post(String path, Object body) {
    return post(path, body, HttpHeaders.EMPTY);
  }

  protected ApiResponse post(String path, Object body, HttpHeaders extraHeaders) {
    RestClient.RequestBodySpec spec = http().post().uri(path)
        .headers(h -> h.addAll(extraHeaders))
        .contentType(MediaType.APPLICATION_JSON);
    if (body != null) {
      spec.body(body);
    }
    ResponseEntity<Map<String, Object>> response = spec.retrieve()
        .onStatus(status -> true, (request, resp) -> { })
        .toEntity(MAP);
    return new ApiResponse(response.getStatusCode().value(), response.getBody(), response.getHeaders());
  }

  protected ApiResponse get(String path) {
    ResponseEntity<Map<String, Object>> response = http().get().uri(path)
        .retrieve()
        .onStatus(status -> true, (request, resp) -> { })
        .toEntity(MAP);
    return new ApiResponse(response.getStatusCode().value(), response.getBody(), response.getHeaders());
  }

  protected String getText(String path) {
    return http().get().uri(path).retrieve().body(String.class);
  }

  protected int countConfirmedAppointments() {
    return jdbc.queryForObject("SELECT count(*) FROM appointment WHERE status = 'CONFIRMED'", Integer.class);
  }
}

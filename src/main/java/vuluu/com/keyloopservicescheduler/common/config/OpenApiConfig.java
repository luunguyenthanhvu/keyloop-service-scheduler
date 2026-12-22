package vuluu.com.keyloopservicescheduler.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.servers.ServerVariable;
import io.swagger.v3.oas.models.servers.ServerVariables;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata (REQ-4.3, T5.4, D5-7). The generated spec is committed as {@code docs/api/openapi.yaml}: it is the
 * client mock for API consumers and is kept equal to the code by {@code OpenApiSpecIT}.
 *
 * <p>Deterministic on purpose: fixed metadata (no build time or version from the build), keys sorted
 * ({@code springdoc.writer-with-order-by-keys}), and a server URL that does not depend on the request. The server is a
 * template {@code {baseUrl}}: no hosted instance exists, so the spec does not claim one; the default is the local
 * {@code docker compose up} run and a consumer sets their own base URL.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

  static final String DESCRIPTION = """
      Backend of the Unified Service Scheduler (Keyloop take-home, Scenario A). A client requests a service \
      appointment for a vehicle, a service type and a dealership at a desired start time. The appointment is \
      confirmed only if a service bay of the required type and a technician with the required skill are both free \
      for the whole service duration (computed by the server).

      Errors are RFC 9457 problem details (`application/problem+json`) with a machine-readable `code` and the \
      `requestId` of the request (also in the `X-Request-Id` response header). A 409 lists every `reasons` value \
      that applies and up to three `suggestedStartTimes`.

      Times: send ISO-8601 with an offset; responses give UTC and dealership-local times. Bookings must start on a \
      15-minute boundary in the dealership's local time, in the future and at most 90 days ahead.""";

  @Bean
  OpenAPI schedulerOpenApi() {
    ServerVariable baseUrl = new ServerVariable()
        ._default("http://localhost:8080")
        .description("Base URL of a running instance. The default is the local run (docker compose up --build); "
            + "no hosted instance exists.");
    return new OpenAPI()
        .info(new Info()
            .title("Unified Service Scheduler API")
            .version("v1")
            .description(DESCRIPTION))
        .servers(List.of(new Server()
            .url("{baseUrl}")
            .description("Set baseUrl to the instance you run")
            .variables(new ServerVariables().addServerVariable("baseUrl", baseUrl))));
  }
}

package vuluu.com.keyloopservicescheduler.common.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Request id (OQ-24, T5.1, D5-1). Ordered first, so every response carries {@value #HEADER}: 2xx, the service's
 * 4xx, Spring MVC's own 400/404/405 and the 500 rendered by {@code ApiExceptionHandler}.
 *
 * <ul>
 *   <li>An incoming {@value #HEADER} is kept only if it matches {@link #SAFE}: a UUID or {@code [A-Za-z0-9-]{1,64}}
 *       (a UUID is a special case of the second form). Anything else (CR/LF, spaces, percent-encoding, unicode, too
 *       long, empty) is replaced by a new random UUID and never echoed, so a client cannot inject lines or fields into
 *       the logs.</li>
 *   <li>The id is put in the MDC under {@value #MDC_KEY} (a field of every JSON log line, P-6) and set on the response
 *       before the chain runs, so it is there even when the request fails.</li>
 *   <li>The MDC key is removed in {@code finally}: servlet threads are reused, and a stale id would otherwise be
 *       logged for the next request on the same thread.</li>
 * </ul>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Request-Id";
  public static final String MDC_KEY = "requestId";

  /** UUIDs are covered too: 36 characters of hex digits and hyphens. */
  static final Pattern SAFE = Pattern.compile("[A-Za-z0-9-]{1,64}");

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String requestId = resolve(request.getHeader(HEADER));
    MDC.put(MDC_KEY, requestId);
    response.setHeader(HEADER, requestId);
    try {
      chain.doFilter(request, response);
    } finally {
      MDC.remove(MDC_KEY);
    }
  }

  /** The client's id if it is safe, otherwise a new random UUID. */
  static String resolve(String candidate) {
    return candidate != null && SAFE.matcher(candidate).matches() ? candidate : UUID.randomUUID().toString();
  }

  /** The current request's id, or null outside a request (used by the error body, D5-1). */
  public static String current() {
    return MDC.get(MDC_KEY);
  }
}

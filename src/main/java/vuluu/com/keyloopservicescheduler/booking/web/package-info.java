/**
 * Booking HTTP layer: controllers and request/response DTOs ({@code dto}, Java records).
 *
 * <p>Sees only DTOs and the {@code booking.service} API. Must not import {@code domain} (entities, repositories);
 * enforced by {@code ArchitectureTest}. Input is validated here with {@code jakarta.validation} (P-8 revised, P-11).
 */
package vuluu.com.keyloopservicescheduler.booking.web;

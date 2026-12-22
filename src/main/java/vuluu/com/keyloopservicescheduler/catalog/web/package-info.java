/**
 * Reference data HTTP layer (T5.6, NICE): read-only lists of dealerships and service types, so a client can find the
 * ids the booking API needs. Controllers and response records ({@code dto}) only.
 *
 * <p>Like {@code booking.web}, it must not import {@code domain}; enforced by {@code ArchitectureTest} (P-8, P-11).
 */
package vuluu.com.keyloopservicescheduler.catalog.web;

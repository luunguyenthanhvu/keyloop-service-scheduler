/**
 * Generic observability (OQ-24, Phase 5): the {@code X-Request-Id} filter that puts the request id in the log
 * context. Shared by every feature, so it must not depend on one (ArchitectureTest). Booking-specific log lines and
 * metrics live in {@code booking/service/BookingTelemetry} (D5-3).
 */
package vuluu.com.keyloopservicescheduler.common.observability;

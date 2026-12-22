package vuluu.com.keyloopservicescheduler.domain;

import org.springframework.data.jpa.repository.JpaRepository;

/** Idempotency keys of successful bookings (OQ-18, T6.2); read by primary key only. */
public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, String> {
}

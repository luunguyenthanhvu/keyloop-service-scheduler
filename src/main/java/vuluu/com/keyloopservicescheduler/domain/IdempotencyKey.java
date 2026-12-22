package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/**
 * An {@code Idempotency-Key} of a successful booking (OQ-18, T6.2, D6-4..D6-6; table and invariant in
 * V3__idempotency_key.sql).
 *
 * <p>Written inside the insert-attempt transaction, first: {@link #pending} (appointment id null), then the D3-3 row
 * locks, the appointment, and {@link #complete} with its id. One transaction, so a committed row always has an
 * appointment id; a NULL is only ever visible to the attempt that wrote it.
 *
 * <p>{@link Persistable}: the key is assigned by the client, so Spring Data would otherwise {@code merge} it, which
 * reads first and could overwrite a row another request committed. {@code isNew} makes {@code save} a plain
 * {@code persist} (an INSERT that waits on, then fails on, the primary key).
 */
@Entity
@Table(name = "idempotency_key")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IdempotencyKey implements Persistable<String> {

  /** The client's key, {@code [A-Za-z0-9-]{1,64}} (checked by the API and by idempotency_key_format). */
  @Id
  @Column(name = "key", nullable = false, length = 64)
  private String key;

  /** SHA-256 (hex) of the canonical request, never of the raw bytes (D6-4). */
  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "request_hash", nullable = false, length = 64)
  private String requestHash;

  /** Null only inside the attempt transaction that wrote the row (see the class comment). */
  @Column(name = "appointment_id")
  private Long appointmentId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Transient
  private boolean isNew;

  /** Step 1 of the attempt: the key without its appointment yet. */
  public static IdempotencyKey pending(String key, String requestHash, Instant createdAt) {
    IdempotencyKey row = new IdempotencyKey();
    row.key = key;
    row.requestHash = requestHash;
    row.createdAt = createdAt;
    row.isNew = true;
    return row;
  }

  /** Step 4 of the attempt, in the same transaction: the appointment the key now stands for. */
  public void complete(long appointmentId) {
    this.appointmentId = appointmentId;
  }

  @Override
  public String getId() {
    return key;
  }

  @Override
  public boolean isNew() {
    return isNew;
  }

  @PostPersist
  @PostLoad
  void markNotNew() {
    this.isNew = false;
  }
}

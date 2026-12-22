package vuluu.com.keyloopservicescheduler.common.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The two programmatic transaction templates of the booking flows, as beans so services take them by constructor
 * injection (Lombok {@code @RequiredArgsConstructor} + {@code @Qualifier}, copied by {@code lombok.config}). Same
 * settings as before (Phase 2/3): reads in a read-only transaction; each write attempt in its own READ COMMITTED
 * transaction (OQ-17, D4-1). A {@link TransactionTemplate} is thread-safe once configured, so one instance is shared.
 */
@Configuration(proxyBeanMethods = false)
public class TransactionConfig {

  public static final String READ_ONLY = "readOnlyTx";
  public static final String READ_COMMITTED = "readCommittedTx";

  @Bean(READ_ONLY)
  @Qualifier(READ_ONLY)
  TransactionTemplate readOnlyTx(PlatformTransactionManager transactionManager) {
    return readOnly(transactionManager);
  }

  @Bean(READ_COMMITTED)
  @Qualifier(READ_COMMITTED)
  TransactionTemplate readCommittedTx(PlatformTransactionManager transactionManager) {
    return readCommitted(transactionManager);
  }

  /** Read-only template; also used by unit tests that build services by hand. */
  public static TransactionTemplate readOnly(PlatformTransactionManager transactionManager) {
    TransactionTemplate template = new TransactionTemplate(transactionManager);
    template.setReadOnly(true);
    return template;
  }

  /** READ COMMITTED template for one write attempt; also used by unit tests that build services by hand. */
  public static TransactionTemplate readCommitted(PlatformTransactionManager transactionManager) {
    TransactionTemplate template = new TransactionTemplate(transactionManager);
    template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    return template;
  }
}

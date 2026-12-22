package vuluu.com.keyloopservicescheduler.booking.service;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/** First choice: lowest id, predictable and easy to test (OQ-8). After a clash: a random free one (D3-4). */
@Component
public class ByIdCandidateOrdering implements CandidateOrdering {

  @Override
  public List<Long> technicians(List<Long> freeTechnicianIds) {
    return freeTechnicianIds.stream().sorted().toList();
  }

  @Override
  public List<Long> bays(List<Long> freeBayIds) {
    return freeBayIds.stream().sorted().toList();
  }

  /** Random, so requests that lost the same race spread out instead of clashing again on the next lowest id. */
  @Override
  public long replacement(List<Long> freeIds) {
    return freeIds.get(ThreadLocalRandom.current().nextInt(freeIds.size()));
  }
}

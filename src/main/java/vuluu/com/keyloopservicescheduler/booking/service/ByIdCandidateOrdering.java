package vuluu.com.keyloopservicescheduler.booking.service;

import java.util.List;
import org.springframework.stereotype.Component;

/** Lowest id first: predictable and easy to test (OQ-8). */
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
}

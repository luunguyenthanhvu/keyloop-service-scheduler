package vuluu.com.keyloopservicescheduler.booking;

import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ByIdCandidateOrdering implements CandidateOrdering {

  @Override
  public List<Long> technicians(List<Long> freeTechnicianIds, BookingSlot slot) {
    return freeTechnicianIds.stream().sorted().toList();
  }

  @Override
  public List<Long> bays(List<Long> freeBayIds, BookingSlot slot) {
    return freeBayIds.stream().sorted().toList();
  }
}

package vuluu.com.keyloopservicescheduler.booking;

import java.util.List;

/**
 * Order in which free technicians and bays are tried (OQ-8). The default is by id, which is
 * predictable and easy to test. A load-balancing strategy (fewest booked minutes) is a swap of
 * this one bean; see the design doc.
 */
public interface CandidateOrdering {

  List<Long> technicians(List<Long> freeTechnicianIds, BookingSlot slot);

  List<Long> bays(List<Long> freeBayIds, BookingSlot slot);
}

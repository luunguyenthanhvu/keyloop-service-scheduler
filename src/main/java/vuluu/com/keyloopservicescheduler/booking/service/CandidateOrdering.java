package vuluu.com.keyloopservicescheduler.booking.service;

import java.util.List;

/**
 * Order in which free technicians and bays are tried (OQ-8). The system assigns; the client never picks. Another
 * strategy (e.g. least booked minutes) is a swap of this one bean.
 */
public interface CandidateOrdering {

  List<Long> technicians(List<Long> freeTechnicianIds);

  List<Long> bays(List<Long> freeBayIds);
}

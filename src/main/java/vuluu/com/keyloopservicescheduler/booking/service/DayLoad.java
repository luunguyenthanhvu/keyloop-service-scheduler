package vuluu.com.keyloopservicescheduler.booking.service;

import java.util.List;
import vuluu.com.keyloopservicescheduler.domain.BusyTime;

/**
 * One range's resource load for the slot engine (OQ-7): busy-time rows per resource type, read by
 * {@link SchedulingDataLoader#dayLoad} with one query per type.
 */
public record DayLoad(List<BusyTime> technicians, List<BusyTime> bays, List<BusyTime> vehicle) {
}

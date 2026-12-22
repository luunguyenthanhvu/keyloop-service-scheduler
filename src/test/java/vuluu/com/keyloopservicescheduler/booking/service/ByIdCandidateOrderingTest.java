package vuluu.com.keyloopservicescheduler.booking.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ByIdCandidateOrderingTest {

  final ByIdCandidateOrdering ordering = new ByIdCandidateOrdering();

  @Test
  @DisplayName("OQ-8: the first choice is the lowest id, for technicians and bays")
  void lowestIdFirst() {
    assertThat(ordering.technicians(List.of(9L, 4L, 7L))).containsExactly(4L, 7L, 9L);
    assertThat(ordering.bays(List.of(8L, 3L))).containsExactly(3L, 8L);
  }

  @Test
  @DisplayName("D3-4: a replacement is always one of the free ids, and not always the same one")
  void replacementSpreadsOut() {
    List<Long> free = List.of(4L, 7L, 9L);
    Set<Long> picked = new HashSet<>();
    for (int i = 0; i < 1000; i++) {
      picked.add(ordering.replacement(free));
    }
    assertThat(picked).containsExactlyInAnyOrderElementsOf(free);
  }
}

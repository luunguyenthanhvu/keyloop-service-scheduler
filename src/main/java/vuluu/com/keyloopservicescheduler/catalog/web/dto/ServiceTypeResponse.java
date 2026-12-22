package vuluu.com.keyloopservicescheduler.catalog.web.dto;

/**
 * A service type as reference data (T5.6): default duration in minutes (OQ-4; a dealership may override it), the
 * code of the skill a technician needs (OQ-9) and the bay type it needs (OQ-10).
 */
public record ServiceTypeResponse(
    long id,
    String code,
    String name,
    int defaultDurationMinutes,
    String requiredSkill,
    String requiredBayType) {
}

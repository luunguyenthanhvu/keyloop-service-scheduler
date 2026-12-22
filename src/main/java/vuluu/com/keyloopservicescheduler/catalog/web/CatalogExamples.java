package vuluu.com.keyloopservicescheduler.catalog.web;

/**
 * OpenAPI examples for the reference data (T5.4, T5.6): real responses captured from the demo seed
 * (docs/curl-examples.md). The dealership example shows the first seeded dealership only.
 */
final class CatalogExamples {

  static final String DEALERSHIPS = """
      [
        {
          "id": 1,
          "name": "Keyloop Demo London",
          "timeZone": "Europe/London",
          "openingHours": [
            {
              "dayOfWeek": "MONDAY",
              "opens": "08:00:00",
              "closes": "17:00:00"
            },
            {
              "dayOfWeek": "TUESDAY",
              "opens": "08:00:00",
              "closes": "17:00:00"
            },
            {
              "dayOfWeek": "WEDNESDAY",
              "opens": "08:00:00",
              "closes": "17:00:00"
            },
            {
              "dayOfWeek": "THURSDAY",
              "opens": "08:00:00",
              "closes": "17:00:00"
            },
            {
              "dayOfWeek": "FRIDAY",
              "opens": "08:00:00",
              "closes": "17:00:00"
            }
          ],
          "serviceDurations": []
        }
      ]""";

  static final String SERVICE_TYPES = """
      [
        {
          "id": 1,
          "code": "OIL_CHANGE",
          "name": "Oil and filter change",
          "defaultDurationMinutes": 60,
          "requiredSkill": "GENERAL_MAINTENANCE",
          "requiredBayType": "GENERAL"
        },
        {
          "id": 2,
          "code": "ANNUAL_SERVICE",
          "name": "Annual service",
          "defaultDurationMinutes": 120,
          "requiredSkill": "GENERAL_MAINTENANCE",
          "requiredBayType": "GENERAL"
        },
        {
          "id": 3,
          "code": "EV_BATTERY_CHECK",
          "name": "EV battery health check",
          "defaultDurationMinutes": 90,
          "requiredSkill": "EV_HIGH_VOLTAGE",
          "requiredBayType": "EV"
        },
        {
          "id": 4,
          "code": "WHEEL_ALIGNMENT",
          "name": "Four-wheel alignment",
          "defaultDurationMinutes": 60,
          "requiredSkill": "WHEEL_ALIGNMENT",
          "requiredBayType": "ALIGNMENT"
        }
      ]""";

  private CatalogExamples() {
  }
}

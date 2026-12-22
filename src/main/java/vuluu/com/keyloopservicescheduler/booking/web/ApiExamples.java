package vuluu.com.keyloopservicescheduler.booking.web;

/**
 * OpenAPI examples (T5.4, D5-7): real responses captured from the demo run on the seed data (docs/curl-examples.md),
 * pretty-printed. Dates are those of the capture run, so they are illustrations, not requests to replay; the
 * runnable examples are in docs/curl-examples.md. {@link #PROBLEM_422_STARTED} is the one exception: a started
 * appointment cannot be produced against the live clock, so it is built from the ErrorCode template.
 */
final class ApiExamples {

  static final String PROBLEM_JSON = "application/problem+json";

  static final String APPOINTMENT_CONFIRMED = """
      {
        "id": 1,
        "status": "CONFIRMED",
        "startTime": "2026-12-29T09:00:00Z",
        "endTime": "2026-12-29T10:00:00Z",
        "localStartTime": "2026-12-29T09:00:00",
        "localEndTime": "2026-12-29T10:00:00",
        "timeZone": "Europe/London",
        "dealership": {
          "id": 1,
          "name": "Keyloop Demo London"
        },
        "serviceType": {
          "id": 1,
          "code": "OIL_CHANGE",
          "name": "Oil and filter change"
        },
        "vehicle": {
          "id": 1,
          "vin": "WVWZZZ1JZXW000001",
          "make": "Volkswagen",
          "model": "Golf"
        },
        "customer": {
          "id": 1,
          "name": "Emma Wilson"
        },
        "technician": {
          "id": 1,
          "name": "Alice Turner"
        },
        "serviceBay": {
          "id": 1,
          "name": "LDN General 1"
        },
        "createdAt": "2026-12-22T08:00:50.638920Z",
        "cancelledAt": null
      }""";

  static final String APPOINTMENT_CANCELLED = """
      {
        "id": 1,
        "status": "CANCELLED",
        "startTime": "2026-12-29T09:00:00Z",
        "endTime": "2026-12-29T10:00:00Z",
        "localStartTime": "2026-12-29T09:00:00",
        "localEndTime": "2026-12-29T10:00:00",
        "timeZone": "Europe/London",
        "dealership": {
          "id": 1,
          "name": "Keyloop Demo London"
        },
        "serviceType": {
          "id": 1,
          "code": "OIL_CHANGE",
          "name": "Oil and filter change"
        },
        "vehicle": {
          "id": 1,
          "vin": "WVWZZZ1JZXW000001",
          "make": "Volkswagen",
          "model": "Golf"
        },
        "customer": {
          "id": 1,
          "name": "Emma Wilson"
        },
        "technician": {
          "id": 1,
          "name": "Alice Turner"
        },
        "serviceBay": {
          "id": 1,
          "name": "LDN General 1"
        },
        "createdAt": "2026-12-22T08:00:50.638920Z",
        "cancelledAt": "2026-12-22T08:00:51.396782Z"
      }""";

  static final String DAY_AVAILABILITY = """
      {
        "dealershipId": 1,
        "serviceTypeId": 1,
        "vehicleId": null,
        "date": "2026-12-29",
        "timeZone": "Europe/London",
        "durationMinutes": 60,
        "startTimes": [
          {
            "startTime": "2026-12-29T08:00:00Z",
            "endTime": "2026-12-29T09:00:00Z",
            "localStartTime": "2026-12-29T08:00:00Z",
            "localEndTime": "2026-12-29T09:00:00Z"
          },
          {
            "startTime": "2026-12-29T08:15:00Z",
            "endTime": "2026-12-29T09:15:00Z",
            "localStartTime": "2026-12-29T08:15:00Z",
            "localEndTime": "2026-12-29T09:15:00Z"
          }
        ]
      }""";

  static final String PROBLEM_400 = """
      {
        "detail": "Malformed request body: Unrecognized property \\"endTime\\", not marked as ignorable \
      (4 known properties: \\"vehicleId\\", \\"serviceTypeId\\", \\"dealershipId\\", \\"startTime\\")",
        "status": 400,
        "title": "Bad Request",
        "code": "INVALID_REQUEST",
        "requestId": "720bb080-a6f9-439c-b7bc-70f24d393961"
      }""";

  static final String PROBLEM_400_ID = """
      {
        "detail": "Failed to convert 'id' with value: 'abc'",
        "status": 400,
        "title": "Bad Request",
        "code": "INVALID_REQUEST",
        "requestId": "demo-400-id"
      }""";

  static final String PROBLEM_400_PARAM = """
      {
        "detail": "Required parameter 'date' is not present.",
        "status": 400,
        "title": "Bad Request",
        "code": "INVALID_REQUEST",
        "requestId": "demo-400-param"
      }""";

  static final String PROBLEM_404_VEHICLE = """
      {
        "detail": "Vehicle 999 does not exist",
        "status": 404,
        "title": "Not Found",
        "code": "NOT_FOUND",
        "requestId": "3474fcf3-e6a0-4ac3-95e0-c970f9ef7cb5"
      }""";

  static final String PROBLEM_404_APPOINTMENT = """
      {
        "detail": "Appointment 999 does not exist",
        "status": 404,
        "title": "Not Found",
        "code": "NOT_FOUND",
        "requestId": "2fbf629a-bf1a-47bb-97ef-c505fca1f7af"
      }""";

  static final String PROBLEM_404_DEALERSHIP = """
      {
        "detail": "Dealership 99 does not exist",
        "status": 404,
        "title": "Not Found",
        "code": "NOT_FOUND",
        "requestId": "demo-404-d"
      }""";

  static final String PROBLEM_409 = """
      {
        "detail": "The requested slot cannot be booked: [NO_QUALIFIED_TECHNICIAN_AVAILABLE, VEHICLE_ALREADY_BOOKED]",
        "status": 409,
        "title": "Conflict",
        "code": "NOT_BOOKABLE",
        "reasons": [
          "NO_QUALIFIED_TECHNICIAN_AVAILABLE",
          "VEHICLE_ALREADY_BOOKED"
        ],
        "conflictingAppointmentId": 1,
        "suggestedStartTimes": [
          {
            "startTime": "2026-12-29T11:30:00Z",
            "endTime": "2026-12-29T13:00:00Z",
            "localStartTime": "2026-12-29T11:30:00Z",
            "localEndTime": "2026-12-29T13:00:00Z"
          },
          {
            "startTime": "2026-12-29T11:45:00Z",
            "endTime": "2026-12-29T13:15:00Z",
            "localStartTime": "2026-12-29T11:45:00Z",
            "localEndTime": "2026-12-29T13:15:00Z"
          },
          {
            "startTime": "2026-12-29T12:00:00Z",
            "endTime": "2026-12-29T13:30:00Z",
            "localStartTime": "2026-12-29T12:00:00Z",
            "localEndTime": "2026-12-29T13:30:00Z"
          }
        ],
        "requestId": "f17bf73f-264b-435c-98d9-1fefb749bda5"
      }""";

  static final String PROBLEM_409_CANCELLED = """
      {
        "detail": "Appointment 1 is already cancelled",
        "status": 409,
        "title": "Conflict",
        "code": "APPOINTMENT_ALREADY_CANCELLED",
        "requestId": "074da6dc-f501-45a8-9ecb-5e0ad1a78f59"
      }""";

  static final String PROBLEM_422 = """
      {
        "detail": "The appointment (2026-12-29T20:00 to 2026-12-29T21:00 Europe/London) must fit inside \
      one opening interval of the dealership",
        "status": 422,
        "title": "Unprocessable Content",
        "code": "OUTSIDE_OPENING_HOURS",
        "requestId": "ca4b24fd-6cee-40e8-a8d0-ce3a96ab9e2d"
      }""";

  static final String PROBLEM_422_STARTED = """
      {
        "detail": "Appointment 1 has already started (start 2026-12-29T09:00:00Z)",
        "status": 422,
        "title": "Unprocessable Content",
        "code": "APPOINTMENT_ALREADY_STARTED",
        "requestId": "074da6dc-f501-45a8-9ecb-5e0ad1a78f59"
      }""";

  private ApiExamples() {
  }
}

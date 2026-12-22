# cURL examples (REQ-4.3, T5.4, D5-8)

The client of this backend is mocked with these cURL calls and with the OpenAPI spec [`docs/api/openapi.yaml`](api/openapi.yaml) (Swagger UI at `http://localhost:8080/swagger-ui.html` while the app runs). They cover every endpoint and every status the API returns. Each command below was **run as written**, in this order, on a fresh demo database; the responses are the real ones from that run (22 Dec 2026, so `DAY` was `2026-12-29`).

## Before you start

```bash
docker compose up --build        # app (profiles demo,json) + PostgreSQL, seed data loaded
# ... run the examples in order ...
docker compose down -v           # stop and delete the data; the next run starts from the seed again
```

The ids below (appointment 1, 2, 3...) assume a fresh database and the examples run in order. Your dates, `createdAt` / `cancelledAt` and generated request ids will differ.

**The date.** Bookings must be in the future and at most 90 days ahead, so no fixed date keeps working. Every example takes its date from one shell variable, the next Tuesday (both dealerships are open on Tuesday):

```bash
BASE=http://localhost:8080
DAY=$(date -d "next tuesday" +%F 2>/dev/null || date -v+1d -v+tue +%F)   # GNU date || BSD/macOS date
echo "$DAY"
# If neither works: set it by hand to any Tuesday within the next 90 days, for example DAY=2027-01-05
```

In winter London is on UTC, so `09:00:00Z` is 09:00 local time. In summer (BST) use `08:00:00Z` for 09:00 local, or send a local offset as in the Ho Chi Minh example (`+07:00`).

**Output shown.** Headers are cut to the status line, `Location`, `X-Request-Id` and `Content-Type`; JSON is pretty-printed; the day listing is cut after three starts.

**Seed data** (`db/seed/V100__demo_data.sql`, `demo` profile only):

| Kind | Ids |
|---|---|
| Dealerships | 1 London (Europe/London, Mon-Fri 08:00-17:00), 2 Ho Chi Minh (Asia/Ho_Chi_Minh, Mon-Sat 08:00-12:00 and 13:00-17:30) |
| Service types | 1 OIL_CHANGE 60 min, 2 ANNUAL_SERVICE 120 min (150 in Ho Chi Minh), 3 EV_BATTERY_CHECK 90 min (EV bay, EV skill), 4 WHEEL_ALIGNMENT 60 min |
| Technicians | London: 1 Alice (general + EV, the only EV technician), 2 Ben (general + alignment), 3 Carol (general); Ho Chi Minh: 4 An (all), 5 Hoa (general) |
| Vehicles | 1 VW Golf, 2 Tesla Model 3 (same owner), 3 Range Rover, 4 Nissan Leaf, 5 Toyota Vios |
| Shifts (`db/seed/V101__demo_shifts.sql`, Phase 6) | Alice (technician 1) works Mon-Fri 08:00-13:00; every other technician has no shift rows and works the opening hours |

**What cURL cannot show.** These are covered by tests instead:
- **Cancel after the start (422 `APPOINTMENT_ALREADY_STARTED`):** the server clock decides (OQ-19, injected `Clock`), and a booking must start in the future, so a client cannot create an appointment that has already started. Covered by `CancelApiIT` and `F3FlowIT`, which move a test clock.
- **A lost race (`SLOT_TAKEN_CONCURRENTLY`, `booking_conflict_total`):** needs two inserts between the pre-check and the insert. Covered by `BookingConcurrencyIT`, `BookingMetricsIT` and `StructuredLoggingIT`, which force it through the test seam (P-3).
- **Two requests with the same `Idempotency-Key` at the same time:** one books, the other waits on the key and then replays it (or gets 422 for a different body). Covered by `IdempotencyConcurrencyIT`, which forces the timing through the test seam (P-3).
- **500 `INTERNAL_ERROR`:** no request causes one on purpose. Covered by `RequestIdApiIT` and `BookingMetricsIT`.
- **503 `SERVICE_UNAVAILABLE` (with `Retry-After: 5`):** returned when the database cannot be reached, a transaction cannot start or a query times out (D5-11). Stopping the database during a demo would show it; it is covered by `RequestIdApiIT`, `ApiExceptionHandlerTest`, `ErrorCodeTest` and `BookingServiceTest`.
- **A raw CR/LF inside `X-Request-Id`:** over HTTP a raw CR/LF ends the header line, so `-H $'X-Request-Id: abc\r\ninjected: 1'` arrives as two headers and the server only sees the valid id `abc` (tried in the run above). A newline can reach the id only in an encoded form, which the example below uses. The raw value is tested directly in `RequestIdFilterTest` and `RequestIdApiIT`.

**Logs.** The `app` service writes one ECS JSON line per booking outcome, per lost race and per cancel, with the request id; for example `docker compose logs app | grep demo-book-1` after the first booking shows:

```json
{"@timestamp":"2026-12-22T08:20:38.003878977Z","log":{"level":"INFO","logger":"vuluu.com.keyloopservicescheduler.booking.service.BookingTelemetry"},"process":{"pid":32453,"thread":{"name":"http-nio-8080-exec-9"}},"service":{"name":"keyloop-service-scheduler","version":"0.0.1-SNAPSHOT"},"message":"Booking confirmed appointmentId=1 technicianId=1 bayId=1 attempts=1","requestId":"demo-book-1","outcome":"confirmed","appointmentId":1,"technicianId":1,"bayId":1,"attempts":1,"ecs":{"version":"8.11"}}
```

## Reference data (T5.6)

The ids the booking API needs.

Two dealerships: London (UTC/BST) and Ho Chi Minh (UTC+7, lunch break 12:00-13:00, Saturday open, ANNUAL_SERVICE overridden to 150 minutes).

```bash
curl -si "$BASE/api/v1/dealerships"
```

```http
HTTP/1.1 200
X-Request-Id: c99c763a-a2d2-4f4e-91d6-80c928ed157f
Content-Type: application/json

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
  },
  {
    "id": 2,
    "name": "Keyloop Demo Ho Chi Minh",
    "timeZone": "Asia/Ho_Chi_Minh",
    "openingHours": [
      {
        "dayOfWeek": "MONDAY",
        "opens": "08:00:00",
        "closes": "12:00:00"
      },
      {
        "dayOfWeek": "MONDAY",
        "opens": "13:00:00",
        "closes": "17:30:00"
      },
      {
        "dayOfWeek": "TUESDAY",
        "opens": "08:00:00",
        "closes": "12:00:00"
      },
      {
        "dayOfWeek": "TUESDAY",
        "opens": "13:00:00",
        "closes": "17:30:00"
      },
      {
        "dayOfWeek": "WEDNESDAY",
        "opens": "08:00:00",
        "closes": "12:00:00"
      },
      {
        "dayOfWeek": "WEDNESDAY",
        "opens": "13:00:00",
        "closes": "17:30:00"
      },
      {
        "dayOfWeek": "THURSDAY",
        "opens": "08:00:00",
        "closes": "12:00:00"
      },
      {
        "dayOfWeek": "THURSDAY",
        "opens": "13:00:00",
        "closes": "17:30:00"
      },
      {
        "dayOfWeek": "FRIDAY",
        "opens": "08:00:00",
        "closes": "12:00:00"
      },
      {
        "dayOfWeek": "FRIDAY",
        "opens": "13:00:00",
        "closes": "17:30:00"
      },
      {
        "dayOfWeek": "SATURDAY",
        "opens": "08:00:00",
        "closes": "12:00:00"
      },
      {
        "dayOfWeek": "SATURDAY",
        "opens": "13:00:00",
        "closes": "17:30:00"
      }
    ],
    "serviceDurations": [
      {
        "serviceTypeId": 2,
        "durationMinutes": 150
      }
    ]
  }
]
```

```bash
curl -si "$BASE/api/v1/service-types"
```

```http
HTTP/1.1 200
X-Request-Id: 7ce09200-e5ce-45f2-badd-56ed1685cb1c
Content-Type: application/json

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
]
```

## Day availability (F4)

Every bookable start of the dealership-local day, for an oil change (service type 1) in London (dealership 1). Optional `vehicleId` also removes starts that would overlap that vehicle's bookings.

Output cut after the first three starts.

```bash
curl -si "$BASE/api/v1/dealerships/1/availability?serviceTypeId=1&date=$DAY"
```

```http
HTTP/1.1 200
X-Request-Id: 5ab73219-fef8-42c2-9e50-2d42c4b22a56
Content-Type: application/json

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
    },
    {
      "startTime": "2026-12-29T08:30:00Z",
      "endTime": "2026-12-29T09:30:00Z",
      "localStartTime": "2026-12-29T08:30:00Z",
      "localEndTime": "2026-12-29T09:30:00Z"
    },
    "... 30 more"
  ]
}
```

## Book: 201 (F1)

Vehicle 1 (VW Golf), oil change, London, 09:00 UTC (= 09:00 local in winter). The server picks the technician and bay and computes the end. The request id is sent by the client and echoed.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' -H 'X-Request-Id: demo-book-1' \
  -d "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T09:00:00Z\"}"
```

```http
HTTP/1.1 201
X-Request-Id: demo-book-1
Location: http://localhost:8080/api/v1/appointments/1
Content-Type: application/json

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
  "createdAt": "2026-12-22T08:20:37.952060Z",
  "cancelledAt": null
}
```

## Get by id

```bash
curl -si "$BASE/api/v1/appointments/1"
```

```http
HTTP/1.1 200
X-Request-Id: 2a578bdf-34cc-401f-af38-f808aaa2096d
Content-Type: application/json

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
  "createdAt": "2026-12-22T08:20:37.952060Z",
  "cancelledAt": null
}
```

## Book in Ho Chi Minh with a local offset: 201, duration override

Annual service (type 2) for vehicle 4 at 08:00 local (+07:00). Ho Chi Minh overrides the duration to 150 minutes, so it ends 10:30 local.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 4, \"serviceTypeId\": 2, \"dealershipId\": 2, \"startTime\": \"${DAY}T08:00:00+07:00\"}"
```

```http
HTTP/1.1 201
X-Request-Id: 019df404-6a8e-46e9-93e7-214f3ac4e0d9
Location: http://localhost:8080/api/v1/appointments/2
Content-Type: application/json

{
  "id": 2,
  "status": "CONFIRMED",
  "startTime": "2026-12-29T01:00:00Z",
  "endTime": "2026-12-29T03:30:00Z",
  "localStartTime": "2026-12-29T08:00:00",
  "localEndTime": "2026-12-29T10:30:00",
  "timeZone": "Asia/Ho_Chi_Minh",
  "dealership": {
    "id": 2,
    "name": "Keyloop Demo Ho Chi Minh"
  },
  "serviceType": {
    "id": 2,
    "code": "ANNUAL_SERVICE",
    "name": "Annual service"
  },
  "vehicle": {
    "id": 4,
    "vin": "JN1AZ4EH8DM430111",
    "make": "Nissan",
    "model": "Leaf"
  },
  "customer": {
    "id": 3,
    "name": "Le Minh Chau"
  },
  "technician": {
    "id": 4,
    "name": "Nguyen Van An"
  },
  "serviceBay": {
    "id": 6,
    "name": "HCM General 1"
  },
  "createdAt": "2026-12-22T08:20:38.095982Z",
  "cancelledAt": null
}
```

## 409 with one reason and suggestedStartTimes (F5)

First an EV battery check (type 3) for vehicle 2 at 10:00 takes Alice, London's only EV-qualified technician. A second EV check at the same time for vehicle 3 finds a free EV bay but no qualified technician. The 409 suggests the next three bookable starts: 11:30 is the last EV start that ends inside Alice's shift (Mon-Fri 08:00-13:00, Phase 6), so the next two are on Wednesday.

Setup: 201.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 2, \"serviceTypeId\": 3, \"dealershipId\": 1, \"startTime\": \"${DAY}T10:00:00Z\"}"
```

```http
HTTP/1.1 201
X-Request-Id: 09a664ac-2b17-4c2f-905f-5cab204c69d1
Location: http://localhost:8080/api/v1/appointments/3
Content-Type: application/json

{
  "id": 3,
  "status": "CONFIRMED",
  "startTime": "2026-12-29T10:00:00Z",
  "endTime": "2026-12-29T11:30:00Z",
  "localStartTime": "2026-12-29T10:00:00",
  "localEndTime": "2026-12-29T11:30:00",
  "timeZone": "Europe/London",
  "dealership": {
    "id": 1,
    "name": "Keyloop Demo London"
  },
  "serviceType": {
    "id": 3,
    "code": "EV_BATTERY_CHECK",
    "name": "EV battery health check"
  },
  "vehicle": {
    "id": 2,
    "vin": "5YJ3E1EA7KF317000",
    "make": "Tesla",
    "model": "Model 3"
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
    "id": 3,
    "name": "LDN EV 1"
  },
  "createdAt": "2026-12-22T08:20:38.158364Z",
  "cancelledAt": null
}
```

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 3, \"serviceTypeId\": 3, \"dealershipId\": 1, \"startTime\": \"${DAY}T10:00:00Z\"}"
```

```http
HTTP/1.1 409
X-Request-Id: 19cd8a9e-4372-4e76-ba29-40303df4883f
Content-Type: application/problem+json

{
  "detail": "The requested slot cannot be booked: [NO_QUALIFIED_TECHNICIAN_AVAILABLE]",
  "status": 409,
  "title": "Conflict",
  "code": "NOT_BOOKABLE",
  "reasons": [
    "NO_QUALIFIED_TECHNICIAN_AVAILABLE"
  ],
  "suggestedStartTimes": [
    {
      "startTime": "2026-12-29T11:30:00Z",
      "endTime": "2026-12-29T13:00:00Z",
      "localStartTime": "2026-12-29T11:30:00Z",
      "localEndTime": "2026-12-29T13:00:00Z"
    },
    {
      "startTime": "2026-12-30T08:00:00Z",
      "endTime": "2026-12-30T09:30:00Z",
      "localStartTime": "2026-12-30T08:00:00Z",
      "localEndTime": "2026-12-30T09:30:00Z"
    },
    {
      "startTime": "2026-12-30T08:15:00Z",
      "endTime": "2026-12-30T09:45:00Z",
      "localStartTime": "2026-12-30T08:15:00Z",
      "localEndTime": "2026-12-30T09:45:00Z"
    }
  ],
  "requestId": "19cd8a9e-4372-4e76-ba29-40303df4883f"
}
```

## 409 with two reasons and conflictingAppointmentId

Vehicle 1 already has the 09:00-10:00 oil change (appointment 1), and Alice (the only EV technician) is busy then too. Every reason that applies is listed; `conflictingAppointmentId` names the vehicle's overlapping appointment.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 1, \"serviceTypeId\": 3, \"dealershipId\": 1, \"startTime\": \"${DAY}T09:30:00Z\"}"
```

```http
HTTP/1.1 409
X-Request-Id: e055732b-361a-42c0-aef9-16d212c65b02
Content-Type: application/problem+json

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
      "startTime": "2026-12-30T08:00:00Z",
      "endTime": "2026-12-30T09:30:00Z",
      "localStartTime": "2026-12-30T08:00:00Z",
      "localEndTime": "2026-12-30T09:30:00Z"
    },
    {
      "startTime": "2026-12-30T08:15:00Z",
      "endTime": "2026-12-30T09:45:00Z",
      "localStartTime": "2026-12-30T08:15:00Z",
      "localEndTime": "2026-12-30T09:45:00Z"
    }
  ],
  "requestId": "e055732b-361a-42c0-aef9-16d212c65b02"
}
```

## 404 unknown reference

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 999, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T09:00:00Z\"}"
```

```http
HTTP/1.1 404
X-Request-Id: 62a71938-8264-41d8-899e-69c9bf73e1ad
Content-Type: application/problem+json

{
  "detail": "Vehicle 999 does not exist",
  "status": 404,
  "title": "Not Found",
  "code": "NOT_FOUND",
  "requestId": "62a71938-8264-41d8-899e-69c9bf73e1ad"
}
```

## 400 malformed requests

Spring MVC refuses these before the booking service; `code` is INVALID_REQUEST or START_TIME_NOT_ON_GRID.

Bad JSON.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' -d '{"vehicleId": 1,'
```

```http
HTTP/1.1 400
X-Request-Id: 57e9b4b1-6ab6-44f9-b382-383b3f59e9ae
Content-Type: application/problem+json

{
  "detail": "Malformed request body: Unexpected end-of-input within/between Object entries",
  "status": 400,
  "title": "Bad Request",
  "code": "INVALID_REQUEST",
  "requestId": "57e9b4b1-6ab6-44f9-b382-383b3f59e9ae"
}
```

Unknown field: the server computes the end (OQ-4).

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T11:00:00Z\", \"endTime\": \"${DAY}T12:00:00Z\"}"
```

```http
HTTP/1.1 400
X-Request-Id: 2738a371-7225-4c84-8a0a-9296e46cc7d8
Content-Type: application/problem+json

{
  "detail": "Malformed request body: Unrecognized property \"endTime\", not marked as ignorable (4 known properties: \"vehicleId\", \"serviceTypeId\", \"dealershipId\", \"startTime\")",
  "status": 400,
  "title": "Bad Request",
  "code": "INVALID_REQUEST",
  "requestId": "2738a371-7225-4c84-8a0a-9296e46cc7d8"
}
```

No offset (OQ-1).

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T11:00:00\"}"
```

```http
HTTP/1.1 400
X-Request-Id: a3d37ec4-ed00-4eae-bce9-9065a5fbd383
Content-Type: application/problem+json

{
  "detail": "Malformed request body: Text '2026-12-29T11:00:00' could not be parsed at index 19",
  "status": 400,
  "title": "Bad Request",
  "code": "INVALID_REQUEST",
  "requestId": "a3d37ec4-ed00-4eae-bce9-9065a5fbd383"
}
```

Not on the 15-minute grid (OQ-5).

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T11:07:00Z\"}"
```

```http
HTTP/1.1 400
X-Request-Id: 79c90254-aa2a-4918-bb4e-6f344d0de539
Content-Type: application/problem+json

{
  "detail": "startTime must be on a 15-minute boundary in the dealership's local time (was 2026-12-29T11:07 Europe/London)",
  "status": 400,
  "title": "Bad Request",
  "code": "START_TIME_NOT_ON_GRID",
  "requestId": "79c90254-aa2a-4918-bb4e-6f344d0de539"
}
```

## 422 business rules

In the past.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"2020-01-07T09:00:00Z\"}"
```

```http
HTTP/1.1 422
X-Request-Id: 382dcb62-e90d-4787-8d6c-4e0fe6c0410b
Content-Type: application/problem+json

{
  "detail": "startTime must be in the future",
  "status": 422,
  "title": "Unprocessable Content",
  "code": "START_TIME_IN_PAST",
  "requestId": "382dcb62-e90d-4787-8d6c-4e0fe6c0410b"
}
```

More than 90 days ahead.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"2030-01-08T09:00:00Z\"}"
```

```http
HTTP/1.1 422
X-Request-Id: 719d0ae5-2e41-4be4-a8ce-e8ab155d1eea
Content-Type: application/problem+json

{
  "detail": "startTime must be at most 90 days ahead",
  "status": 422,
  "title": "Unprocessable Content",
  "code": "START_TIME_BEYOND_HORIZON",
  "requestId": "719d0ae5-2e41-4be4-a8ce-e8ab155d1eea"
}
```

Outside opening hours (London closes 17:00).

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T20:00:00Z\"}"
```

```http
HTTP/1.1 422
X-Request-Id: 4f04bd6e-aaa0-42a3-ac7f-6890a7c67b45
Content-Type: application/problem+json

{
  "detail": "The appointment (2026-12-29T20:00 to 2026-12-29T21:00 Europe/London) must fit inside one opening interval of the dealership",
  "status": 422,
  "title": "Unprocessable Content",
  "code": "OUTSIDE_OPENING_HOURS",
  "requestId": "4f04bd6e-aaa0-42a3-ac7f-6890a7c67b45"
}
```

Ho Chi Minh lunch break: an appointment must fit one opening interval (OQ-3).

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 5, \"serviceTypeId\": 1, \"dealershipId\": 2, \"startTime\": \"${DAY}T12:00:00+07:00\"}"
```

```http
HTTP/1.1 422
X-Request-Id: 26458d01-2fbb-48c5-a845-9ba67528b9d9
Content-Type: application/problem+json

{
  "detail": "The appointment (2026-12-29T12:00 to 2026-12-29T13:00 Asia/Ho_Chi_Minh) must fit inside one opening interval of the dealership",
  "status": 422,
  "title": "Unprocessable Content",
  "code": "OUTSIDE_OPENING_HOURS",
  "requestId": "26458d01-2fbb-48c5-a845-9ba67528b9d9"
}
```

## Cancel (F3)

Cancel appointment 1, then cancel it again, then an unknown id.

200: CANCELLED, `cancelledAt` set; the 09:00 slot is free again.

```bash
curl -si -X POST "$BASE/api/v1/appointments/1/cancel"
```

```http
HTTP/1.1 200
X-Request-Id: 314032b3-1f0c-459e-b5d3-7a7213bb74bf
Content-Type: application/json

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
  "createdAt": "2026-12-22T08:20:37.952060Z",
  "cancelledAt": "2026-12-22T08:20:38.609396Z"
}
```

409 APPOINTMENT_ALREADY_CANCELLED.

```bash
curl -si -X POST "$BASE/api/v1/appointments/1/cancel"
```

```http
HTTP/1.1 409
X-Request-Id: d1070cd7-4567-49f9-a339-618e6793e739
Content-Type: application/problem+json

{
  "detail": "Appointment 1 is already cancelled",
  "status": 409,
  "title": "Conflict",
  "code": "APPOINTMENT_ALREADY_CANCELLED",
  "requestId": "d1070cd7-4567-49f9-a339-618e6793e739"
}
```

404.

```bash
curl -si -X POST "$BASE/api/v1/appointments/999/cancel"
```

```http
HTTP/1.1 404
X-Request-Id: ae4f3fbb-5b29-4e68-b2e8-dae4134019bf
Content-Type: application/problem+json

{
  "detail": "Appointment 999 does not exist",
  "status": 404,
  "title": "Not Found",
  "code": "NOT_FOUND",
  "requestId": "ae4f3fbb-5b29-4e68-b2e8-dae4134019bf"
}
```

## X-Request-Id and log injection (OQ-24)

An id is kept only if it matches a UUID or `[A-Za-z0-9-]{1,64}`; anything else is replaced by a new UUID and never echoed, so it cannot forge log lines. The same id is in the response header, the problem body and every JSON log line of the request.

Valid: echoed.

```bash
curl -si "$BASE/api/v1/appointments/1" -H 'X-Request-Id: my-trace-123'
```

```http
HTTP/1.1 200
X-Request-Id: my-trace-123
Content-Type: application/json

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
  "createdAt": "2026-12-22T08:20:37.952060Z",
  "cancelledAt": "2026-12-22T08:20:38.609396Z"
}
```

Percent-encoded newline and JSON: replaced by a UUID.

```bash
curl -si "$BASE/api/v1/appointments/1" -H 'X-Request-Id: abc%0A{"level":"ERROR"}'
```

```http
HTTP/1.1 200
X-Request-Id: 90253470-46a2-4c01-9207-ab14cb8319e4
Content-Type: application/json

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
  "createdAt": "2026-12-22T08:20:37.952060Z",
  "cancelledAt": "2026-12-22T08:20:38.609396Z"
}
```

Spaces: replaced.

```bash
curl -si "$BASE/api/v1/appointments/1" -H 'X-Request-Id: has spaces in it'
```

```http
HTTP/1.1 200
X-Request-Id: 94d9c5c3-60d5-44ff-bc2b-cc8a5e63a899
Content-Type: application/json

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
  "createdAt": "2026-12-22T08:20:37.952060Z",
  "cancelledAt": "2026-12-22T08:20:38.609396Z"
}
```

65 characters: replaced.

```bash
curl -si "$BASE/api/v1/appointments/1" -H "X-Request-Id: $(printf 'a%.0s' $(seq 65))"
```

```http
HTTP/1.1 200
X-Request-Id: 39450265-0e30-4081-ab78-f0c70b2a5a1e
Content-Type: application/json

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
  "createdAt": "2026-12-22T08:20:37.952060Z",
  "cancelledAt": "2026-12-22T08:20:38.609396Z"
}
```

Unknown route: Spring's 404 still carries the id.

```bash
curl -si "$BASE/api/v1/no-such-route" -H 'X-Request-Id: demo-404'
```

```http
HTTP/1.1 404
X-Request-Id: demo-404
Content-Type: application/problem+json

{
  "detail": "No static resource api/v1/no-such-route.",
  "status": 404,
  "title": "Not Found",
  "code": "NOT_FOUND",
  "requestId": "demo-404"
}
```

## Technician shifts (T6.1, OQ-11)

Alice, London's only EV-qualified technician, works Mon-Fri 08:00-13:00 (seed V101). She has no appointment at 13:00, but a 90-minute EV battery check (type 3) at 13:00 would end after her shift, so it is refused with the usual reason, and the suggestions skip the afternoon.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 3, \"serviceTypeId\": 3, \"dealershipId\": 1, \"startTime\": \"${DAY}T13:00:00Z\"}"
```

```http
HTTP/1.1 409
X-Request-Id: 8509fc78-8969-418c-85d8-2180915dd0d4
Content-Type: application/problem+json

{
  "detail": "The requested slot cannot be booked: [NO_QUALIFIED_TECHNICIAN_AVAILABLE]",
  "status": 409,
  "title": "Conflict",
  "code": "NOT_BOOKABLE",
  "reasons": [
    "NO_QUALIFIED_TECHNICIAN_AVAILABLE"
  ],
  "suggestedStartTimes": [
    {
      "startTime": "2026-12-30T08:00:00Z",
      "endTime": "2026-12-30T09:30:00Z",
      "localStartTime": "2026-12-30T08:00:00Z",
      "localEndTime": "2026-12-30T09:30:00Z"
    },
    {
      "startTime": "2026-12-30T08:15:00Z",
      "endTime": "2026-12-30T09:45:00Z",
      "localStartTime": "2026-12-30T08:15:00Z",
      "localEndTime": "2026-12-30T09:45:00Z"
    },
    {
      "startTime": "2026-12-30T08:30:00Z",
      "endTime": "2026-12-30T10:00:00Z",
      "localStartTime": "2026-12-30T08:30:00Z",
      "localEndTime": "2026-12-30T10:00:00Z"
    }
  ],
  "requestId": "8509fc78-8969-418c-85d8-2180915dd0d4"
}
```

The EV listing for the same day shows only starts that fit inside her shift and outside her 10:00-11:30 appointment (appointment 3, booked above).

```bash
curl -si "$BASE/api/v1/dealerships/1/availability?serviceTypeId=3&date=$DAY"
```

```http
HTTP/1.1 200
X-Request-Id: d402aeec-fb8e-4838-8069-cf10ed99d9c2
Content-Type: application/json

{
  "dealershipId": 1,
  "serviceTypeId": 3,
  "vehicleId": null,
  "date": "2026-12-29",
  "timeZone": "Europe/London",
  "durationMinutes": 90,
  "startTimes": [
    {
      "startTime": "2026-12-29T08:00:00Z",
      "endTime": "2026-12-29T09:30:00Z",
      "localStartTime": "2026-12-29T08:00:00Z",
      "localEndTime": "2026-12-29T09:30:00Z"
    },
    {
      "startTime": "2026-12-29T08:15:00Z",
      "endTime": "2026-12-29T09:45:00Z",
      "localStartTime": "2026-12-29T08:15:00Z",
      "localEndTime": "2026-12-29T09:45:00Z"
    },
    {
      "startTime": "2026-12-29T08:30:00Z",
      "endTime": "2026-12-29T10:00:00Z",
      "localStartTime": "2026-12-29T08:30:00Z",
      "localEndTime": "2026-12-29T10:00:00Z"
    },
    {
      "startTime": "2026-12-29T11:30:00Z",
      "endTime": "2026-12-29T13:00:00Z",
      "localStartTime": "2026-12-29T11:30:00Z",
      "localEndTime": "2026-12-29T13:00:00Z"
    }
  ]
}
```

## Idempotency-Key (T6.2, OQ-18)

An optional `Idempotency-Key` header (1 to 64 letters, digits or `-`) makes a retried booking safe. First request: an ordinary 201.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-vios-oil-1' \
  -d "{\"vehicleId\": 5, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T15:00:00Z\"}"
```

```http
HTTP/1.1 201
X-Request-Id: 61af08a5-5c46-49c0-84d9-48620a5b845f
Location: http://localhost:8080/api/v1/appointments/4
Content-Type: application/json

{
  "id": 4,
  "status": "CONFIRMED",
  "startTime": "2026-12-29T15:00:00Z",
  "endTime": "2026-12-29T16:00:00Z",
  "localStartTime": "2026-12-29T15:00:00",
  "localEndTime": "2026-12-29T16:00:00",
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
    "id": 5,
    "vin": "MHFXW8EM1K2345678",
    "make": "Toyota",
    "model": "Vios"
  },
  "customer": {
    "id": 4,
    "name": "Pham Quoc Bao"
  },
  "technician": {
    "id": 2,
    "name": "Ben Clarke"
  },
  "serviceBay": {
    "id": 1,
    "name": "LDN General 1"
  },
  "createdAt": "2026-12-22T12:40:32.440779Z",
  "cancelledAt": null
}
```

The same request again (a client retry after a timeout): the same 201 body and `Location`, marked `Idempotent-Replayed: true`. No second appointment is created.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-vios-oil-1' \
  -d "{\"vehicleId\": 5, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T15:00:00Z\"}"
```

```http
HTTP/1.1 201
X-Request-Id: af1b9bbb-d9d8-4f31-814c-bffaf302615b
Location: http://localhost:8080/api/v1/appointments/4
Idempotent-Replayed: true
Content-Type: application/json

{
  "id": 4,
  "status": "CONFIRMED",
  "startTime": "2026-12-29T15:00:00Z",
  "endTime": "2026-12-29T16:00:00Z",
  "localStartTime": "2026-12-29T15:00:00",
  "localEndTime": "2026-12-29T16:00:00",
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
    "id": 5,
    "vin": "MHFXW8EM1K2345678",
    "make": "Toyota",
    "model": "Vios"
  },
  "customer": {
    "id": 4,
    "name": "Pham Quoc Bao"
  },
  "technician": {
    "id": 2,
    "name": "Ben Clarke"
  },
  "serviceBay": {
    "id": 1,
    "name": "LDN General 1"
  },
  "createdAt": "2026-12-22T12:40:32.440779Z",
  "cancelledAt": null
}
```

The same key with a different request (another start time): 422.

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-vios-oil-1' \
  -d "{\"vehicleId\": 5, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T16:00:00Z\"}"
```

```http
HTTP/1.1 422
X-Request-Id: eca4935b-47fa-401c-b186-2fbedd4dc4fa
Content-Type: application/problem+json

{
  "detail": "The Idempotency-Key was already used with a different request",
  "status": 422,
  "title": "Unprocessable Content",
  "code": "IDEMPOTENCY_KEY_REUSED",
  "requestId": "eca4935b-47fa-401c-b186-2fbedd4dc4fa"
}
```

A malformed key: 400 `INVALID_REQUEST`; the key is not echoed. The detail starts with "Malformed request body" although the header is at fault: the `INVALID_REQUEST` message template is shared by every 400 and is unchanged on purpose (D6-10).

```bash
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' -H 'Idempotency-Key: has spaces' \
  -d "{\"vehicleId\": 5, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T15:00:00Z\"}"
```

```http
HTTP/1.1 400
X-Request-Id: f7881b8b-fb4c-4f0d-973b-dd443e630ad7
Content-Type: application/problem+json

{
  "detail": "Malformed request body: header Idempotency-Key must be 1 to 64 characters, each a letter, a digit or '-'",
  "status": 400,
  "title": "Bad Request",
  "code": "INVALID_REQUEST",
  "requestId": "f7881b8b-fb4c-4f0d-973b-dd443e630ad7"
}
```

A replay shows the appointment as it is now (D6-5): after a cancel, the same retry returns the CANCELLED appointment, still as a replayed 201. Only the status lines are shown.

```bash
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/api/v1/appointments/4/cancel"
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-vios-oil-1' \
  -d "{\"vehicleId\": 5, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T15:00:00Z\"}" \
  | grep -oE '^HTTP/1.1 [0-9]+|^Idempotent-Replayed: true|"status":"[A-Z]+"'
```

```text
200
HTTP/1.1 201
Idempotent-Replayed: true
"status":"CANCELLED"
```

The `app` log has one line per replay, with the key (format-checked like the request id) and no personal data: `docker compose logs app | grep replayed`.

## Actuator

No details in health (no authentication, D5-6); build info; booking metrics after the requests above.

```bash
curl -si "$BASE/actuator/health"
```

```http
HTTP/1.1 200
X-Request-Id: 9d250ccf-e86a-4ad0-9d76-5d1cee013658
Content-Type: application/vnd.spring-boot.actuator.v3+json

{
  "groups": [
    "liveness",
    "readiness"
  ],
  "status": "UP"
}
```

```bash
curl -si "$BASE/actuator/info"
```

```http
HTTP/1.1 200
X-Request-Id: fb364be8-f247-4194-8837-dd26be88769c
Content-Type: application/vnd.spring-boot.actuator.v3+json

{
  "app": {
    "name": "keyloop-service-scheduler"
  },
  "build": {
    "artifact": "keyloop-service-scheduler",
    "name": "keyloop-service-scheduler",
    "time": "1980-02-01T00:00:00Z",
    "version": "0.0.1-SNAPSHOT",
    "group": "vuluu.com"
  }
}
```

Only the counters are shown; `booking_duration_seconds_bucket` lines are cut. `booking_conflict_total` appears only after a lost race, which cannot be forced from cURL (see the race tests).

```bash
curl -s "$BASE/actuator/prometheus" | grep -E '^booking_(outcome_total|conflict_total|duration_seconds_count)'
```

```http
booking_duration_seconds_count{result="confirmed"} 4
booking_duration_seconds_count{result="not_bookable"} 3
booking_duration_seconds_count{result="rejected"} 7
booking_duration_seconds_count{result="replayed"} 2
booking_outcome_total{reason="IDEMPOTENCY_KEY_REUSED",result="rejected"} 1.0
booking_outcome_total{reason="NOT_FOUND",result="rejected"} 1.0
booking_outcome_total{reason="NO_QUALIFIED_TECHNICIAN_AVAILABLE",result="not_bookable"} 2.0
booking_outcome_total{reason="NO_QUALIFIED_TECHNICIAN_AVAILABLE+VEHICLE_ALREADY_BOOKED",result="not_bookable"} 1.0
booking_outcome_total{reason="OUTSIDE_OPENING_HOURS",result="rejected"} 2.0
booking_outcome_total{reason="START_TIME_BEYOND_HORIZON",result="rejected"} 1.0
booking_outcome_total{reason="START_TIME_IN_PAST",result="rejected"} 1.0
booking_outcome_total{reason="START_TIME_NOT_ON_GRID",result="rejected"} 1.0
booking_outcome_total{reason="none",result="confirmed"} 4.0
booking_outcome_total{reason="none",result="replayed"} 2.0
```

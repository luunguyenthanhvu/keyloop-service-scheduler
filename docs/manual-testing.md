# Manual testing: Swagger UI and Postman

Two ways to try the API by hand against the running demo app. The automated suite (`docker compose run --rm test`, 446 tests against PostgreSQL in Testcontainers) stays the real proof; these are for exploring and for demos. Every endpoint and status with real responses is also in [curl-examples.md](curl-examples.md).

## 1. Start the app with demo data

```bash
docker compose up --build        # wait for "Started KeyloopServiceSchedulerApplication"
```

The `demo` profile seeds two dealerships, five technicians, bays, customers and vehicles (table in the [README](../README.md#try-it)). The data is fake. To start again from the seed: `docker compose down -v`, then `up` again.

**The demo day.** Bookings must be in the future and at most 90 days ahead, and both dealerships are open on Tuesday. The examples below use **2026-12-29** (the Tuesday after 22 Dec 2026); replace it with the next Tuesday from today. In winter London is on UTC, so `09:00:00Z` is 09:00 local.

## 2. Swagger UI

Open **http://localhost:8080/swagger-ui.html**. Operations are grouped as *Appointments*, *Availability* and *Reference data*. For each one: open it, click **Try it out**, fill the fields, click **Execute**, and read the status, headers and body under *Server response*.

**Prefilled.** *Try it out* already holds a bookable example: the booking body is vehicle 1, oil change, London, **the next Tuesday at 09:00** London time (computed when the app starts), and the availability fields are dealership 1, service type 1 and that day. Pressing *Execute* on them gives steps 3 and 4 below. For the other steps, replace the body with the ones below. `Idempotency-Key` is empty on purpose: type it only where a step says so.

Run the steps in this order on a fresh database; the appointment ids assume that.

| # | Operation | Input | Expected |
|---|---|---|---|
| 1 | `GET /api/v1/dealerships` | none | 200: London (Europe/London) and Ho Chi Minh (Asia/Ho_Chi_Minh) with opening hours |
| 2 | `GET /api/v1/service-types` | none | 200: four service types; the EV battery check needs an EV bay and takes 90 minutes |
| 3 | `GET /api/v1/dealerships/{id}/availability` | id `1`, serviceTypeId `1`, date `2026-12-29` (prefilled) | 200: oil change start times from 08:00 |
| 4 | `POST /api/v1/appointments` | body A (the prefilled example) | 201, `Location: .../appointments/1`, technician and bay assigned, end 10:00 computed by the server |
| 5 | `GET /api/v1/appointments/{id}` | id `1` | 200: the same appointment |
| 6 | `POST /api/v1/appointments` | body B | 201 (appointment 2): Alice, the only EV technician, takes it |
| 7 | `POST /api/v1/appointments` | body C | 409 `NOT_BOOKABLE`, reason `NO_QUALIFIED_TECHNICIAN_AVAILABLE`, `suggestedStartTimes` 11:30, then Wednesday 08:00 and 08:15 |
| 8 | `POST /api/v1/appointments` | body D | 409 with two reasons (`VEHICLE_ALREADY_BOOKED`, `NO_QUALIFIED_TECHNICIAN_AVAILABLE`) and `conflictingAppointmentId: 1` |
| 9 | `POST /api/v1/appointments` | body E | 409: 13:00 is after Alice's shift (Mon-Fri 08:00-13:00); suggestions move to Wednesday |
| 10 | `GET /api/v1/dealerships/{id}/availability` | id `1`, serviceTypeId `3`, date `2026-12-29` | 200: only EV starts that fit Alice's shift and bookings |
| 11 | `POST /api/v1/appointments` | body F, Idempotency-Key `demo-key-1` | 201 (appointment 3) |
| 12 | same as 11, Execute again | same | 201, header `Idempotent-Replayed: true`, same `Location`: no second appointment |
| 13 | `POST /api/v1/appointments` | body G, Idempotency-Key `demo-key-1` | 422 `IDEMPOTENCY_KEY_REUSED` |
| 14 | `POST /api/v1/appointments/{id}/cancel` | id `1` | 200, `status: CANCELLED`, `cancelledAt` set |
| 15 | same as 14, Execute again | id `1` | 409 `APPOINTMENT_ALREADY_CANCELLED` |
| 16 | `POST /api/v1/appointments` | body H | 422 `START_TIME_IN_PAST` |
| 17 | `POST /api/v1/appointments` | body I | 400 `START_TIME_NOT_ON_GRID` |

Request bodies (change the date to your demo day):

```json
A  {"vehicleId": 1, "serviceTypeId": 1, "dealershipId": 1, "startTime": "2026-12-29T09:00:00Z"}
B  {"vehicleId": 2, "serviceTypeId": 3, "dealershipId": 1, "startTime": "2026-12-29T10:00:00Z"}
C  {"vehicleId": 3, "serviceTypeId": 3, "dealershipId": 1, "startTime": "2026-12-29T10:00:00Z"}
D  {"vehicleId": 1, "serviceTypeId": 3, "dealershipId": 1, "startTime": "2026-12-29T09:30:00Z"}
E  {"vehicleId": 3, "serviceTypeId": 3, "dealershipId": 1, "startTime": "2026-12-29T13:00:00Z"}
F  {"vehicleId": 5, "serviceTypeId": 1, "dealershipId": 1, "startTime": "2026-12-29T15:00:00Z"}
G  {"vehicleId": 5, "serviceTypeId": 1, "dealershipId": 1, "startTime": "2026-12-29T16:00:00Z"}
H  {"vehicleId": 1, "serviceTypeId": 1, "dealershipId": 1, "startTime": "2020-01-07T09:00:00Z"}
I  {"vehicleId": 1, "serviceTypeId": 1, "dealershipId": 1, "startTime": "2026-12-29T11:07:00Z"}
```

Paste only the JSON object (from `{` to `}`), not the letter. A local offset works too, for example Ho Chi Minh: `{"vehicleId": 4, "serviceTypeId": 2, "dealershipId": 2, "startTime": "2026-12-29T08:00:00+07:00"}` (201, 150-minute override, local end 10:30).

Swagger UI does not show `X-Request-Id` as a field, but every response carries it, and every error body repeats it as `requestId`. Metrics are at http://localhost:8080/actuator/prometheus (search for `booking_outcome_total`).

## 3. Postman

The collection [postman/keyloop-service-scheduler.postman_collection.json](postman/keyloop-service-scheduler.postman_collection.json) holds **40 requests in 13 folders**: reference data, availability, booking, 409 with suggestions, 404, 400, 422, cancel, technician shifts, Idempotency-Key, X-Request-Id, actuator and a cleanup folder. Each request has tests that check its status and the important fields (**110 assertions**).

**Import.** Postman → *Import* → choose the file. No environment is needed; the collection variables hold:

| Variable | Default | Meaning |
|---|---|---|
| `baseUrl` | `http://localhost:8080` | where the app runs |
| `dayOverride` | empty | set a date (`yyyy-mm-dd`, a Tuesday within 90 days) to pin the demo day; empty = the next Tuesday after today |
| `day`, `dayAfter`, `appt...`, `idem...` | set by the scripts | the demo day and the ids captured from earlier responses |

**Run all.** Right-click the collection → *Run collection* → *Run*. All 40 requests should pass. The last folder cancels what the run booked, and each run uses a new Idempotency-Key, so the collection can be run again and again without resetting the database.

**Single requests.** Requests that use an appointment id (`{{apptOil}}` and similar) take it from an earlier request in the same collection. Run the collection once, or send the booking requests first.

**From the command line** (Newman in Docker, nothing to install):

```bash
docker run --rm -v "$PWD/docs/postman:/etc/newman" --add-host host.docker.internal:host-gateway \
  postman/newman:6-alpine run keyloop-service-scheduler.postman_collection.json \
  --env-var baseUrl=http://host.docker.internal:8080
```

In Git Bash on Windows, prefix the command with `MSYS_NO_PATHCONV=1` and use `$(pwd -W)` instead of `$PWD`.

The expected values assume London in winter (UTC). In summer (BST), London opens at 07:00 UTC, so a few expected start times in the availability and shift checks differ by one hour.

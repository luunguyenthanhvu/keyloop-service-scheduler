# cURL examples (client mock, REQ-4.3)

Start the app first (see the README). These examples use the **demo seed data**: dealership 1 is in `Asia/Ho_Chi_Minh` (UTC+7) and open Monday to Friday, 08:00 to 18:00.

Pick a **weekday within the next 90 days** and set it once:

```bash
DAY=2027-01-04          # change to a future Monday-Friday
API=http://localhost:8080/api/v1
```

## Reference data

```bash
curl -s $API/dealerships     # bays and technicians with their skills
curl -s $API/service-types   # OIL_CHANGE 60m, FULL_SERVICE 180m, EV_BATTERY_CHECK 90m, WHEEL_ALIGNMENT 45m
curl -s $API/vehicles        # vehicle 2 is a Tesla owned by customer 1
```

## 1. Check a slot, then book it

```bash
# Is 09:00 local (02:00Z) free for an EV battery check (service type 3) for vehicle 2?
curl -s "$API/availability?dealershipId=1&serviceTypeId=3&vehicleId=2&startTime=${DAY}T02:00:00Z"
# -> {"available":true,"reasons":[],...,"freeQualifiedTechnicians":1,"freeBays":1}

curl -i -X POST $API/appointments \
  -H 'Content-Type: application/json' -H 'X-Request-Id: demo-001' \
  -d "{\"dealershipId\":1,\"vehicleId\":2,\"serviceTypeId\":3,\"startTime\":\"${DAY}T09:00:00+07:00\"}"
# -> 201 Created, Location: /api/v1/appointments/1
#    technician "Minh Tran" (the only EV-qualified one), serviceBay "EV Bay", end 10:30 local
```

In a query string, `+` must be URL-encoded as `%2B` (`startTime=${DAY}T09:00:00%2B07:00`), or use the `Z` form as above.

## 2. Refusals (409) with every applicable reason

```bash
# Another EV check overlapping the first one, for a different vehicle:
curl -s -X POST $API/appointments -H 'Content-Type: application/json' \
  -d "{\"dealershipId\":1,\"vehicleId\":3,\"serviceTypeId\":3,\"startTime\":\"${DAY}T09:30:00+07:00\"}"
# -> 409 {"code":"NOT_BOOKABLE","reasons":["NO_QUALIFIED_TECHNICIAN_AVAILABLE","NO_BAY_AVAILABLE"]}
#    (Lan Nguyen is free but not EV-qualified; the only EV bay is taken)

# The same vehicle in an overlapping appointment:
curl -s -X POST $API/appointments -H 'Content-Type: application/json' \
  -d "{\"dealershipId\":1,\"vehicleId\":2,\"serviceTypeId\":1,\"startTime\":\"${DAY}T10:00:00+07:00\"}"
# -> 409 {"reasons":["VEHICLE_ALREADY_BOOKED"],"conflictingAppointmentId":1}
```

## 3. Validation errors (400 / 404 / 422)

```bash
# Off the 15-minute grid -> 400 START_TIME_NOT_ON_GRID
curl -s -X POST $API/appointments -H 'Content-Type: application/json' \
  -d "{\"dealershipId\":1,\"vehicleId\":1,\"serviceTypeId\":1,\"startTime\":\"${DAY}T09:10:00+07:00\"}"

# The client may not send an end time -> 400 INVALID_REQUEST (unknown field "endTime")
curl -s -X POST $API/appointments -H 'Content-Type: application/json' \
  -d "{\"dealershipId\":1,\"vehicleId\":1,\"serviceTypeId\":1,\"startTime\":\"${DAY}T09:00:00+07:00\",\"endTime\":\"${DAY}T09:15:00+07:00\"}"

# A 3-hour full service starting 16:00 would end 19:00 -> 422 OUTSIDE_OPENING_HOURS
curl -s -X POST $API/appointments -H 'Content-Type: application/json' \
  -d "{\"dealershipId\":1,\"vehicleId\":1,\"serviceTypeId\":2,\"startTime\":\"${DAY}T16:00:00+07:00\"}"

# Unknown vehicle -> 404 NOT_FOUND
curl -s -X POST $API/appointments -H 'Content-Type: application/json' \
  -d "{\"dealershipId\":1,\"vehicleId\":999,\"serviceTypeId\":1,\"startTime\":\"${DAY}T09:00:00+07:00\"}"
```

## 4. Read and cancel

```bash
curl -s $API/appointments/1
curl -s -X POST $API/appointments/1/cancel     # -> 200, status CANCELLED, slot is free again
curl -s -X POST $API/appointments/1/cancel     # -> 409 APPOINTMENT_ALREADY_CANCELLED
curl -s "$API/availability?dealershipId=1&serviceTypeId=3&startTime=${DAY}T02:00:00Z"   # -> available again
```

## 5. Observability

```bash
curl -s localhost:8080/actuator/health
curl -s localhost:8080/actuator/prometheus | grep -E '^booking_'
# booking_outcome_total{reason="none",result="confirmed"} 1.0
# booking_outcome_total{reason="VEHICLE_ALREADY_BOOKED",result="rejected"} 1.0
# ...
```

The app logs JSON lines; every line of a request carries the same `requestId` (here `demo-001`), which is also returned in the `X-Request-Id` response header.

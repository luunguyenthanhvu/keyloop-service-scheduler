# Domain Glossary: Dealership After-Sales Workshop

Each term has two parts:
- **Stated in the brief**: what [challenge/brief.md](challenge/brief.md) says, quoted. "Not mentioned" means the brief does not name it.
- **General domain knowledge**: how dealership workshops usually work. This is **context, not a requirement**. Anything we adopt from it must first be decided in [open-questions.md](open-questions.md).

The brief places Scenario A in the **"Ownership"** domain: the part of the car lifecycle after sale, where the owner brings the vehicle back for service.

---

## Overview

```
Dealership 1──* ServiceBay
Dealership 1──* Technician *──* Skill/Qualification *──1 ServiceType (requires)
Customer   1──* Vehicle
Appointment *──1 Customer, Vehicle, Dealership, ServiceType, Technician, ServiceBay
```
Only the Appointment associations to customer, vehicle, technician and service bay are stated in the brief. Every other line is general domain knowledge.

---

## Dealership
**Stated in the brief.** A booking is requested "for a specific ... dealership". No attributes given.

**General domain knowledge.**
- A franchised retailer site that sells and services vehicles of one or more brands. The after-sales department (the workshop) does service and repairs.
- Typical attributes: name, address, **time zone**, workshop opening hours per weekday, public holidays and closures.
- Owns its service bays and employs its technicians. Groups often run many dealerships.
- Rule: work is normally booked only within workshop opening hours.

## Customer
**Stated in the brief.** The Appointment record associates "the customer". How the customer is identified is not stated.

**General domain knowledge.**
- The person or company that owns or brings in the vehicle. This may differ from the registered keeper; fleet and company cars are common.
- Typical attributes: name, phone, email, communication preferences.
- One customer can have many vehicles. A vehicle can change owner over time.
- Bookings are often made **by a service advisor on the customer's behalf**, by phone or at the desk, as well as by the customer online.

## Vehicle (VIN)
**Stated in the brief.** A booking is "for a specific vehicle". The Appointment associates "the vehicle". "VIN" (Vehicle Identification Number) appears only in Scenario D.

**General domain knowledge.**
- Identified by a **VIN**: 17 characters (ISO 3779), letters I, O and Q not used. A check digit at position 9 is mandatory in North America but not universal.
- Also has a registration or licence plate, which can change. The VIN does not.
- Typical attributes: VIN, make, model, model year, fuel or powertrain type (ICE, hybrid, EV), mileage.
- Rule: one vehicle is physically in one place, so it cannot be serviced in two overlapping appointments.

## Service type
**Stated in the brief.** A booking is for a specific "service type". A technician must be "qualified", which implies service types have qualification needs. No list of types is given.

**General domain knowledge.**
- A catalogue of workshop jobs: periodic/annual service, oil and filter change, brake pads and discs, tyre fitting, wheel alignment, diagnostics, air-con recharge, EV high-voltage battery check, statutory inspections (for example the UK MOT).
- Typical attributes: code, name, **standard duration**, required skill, sometimes required bay equipment, price.
- Manufacturers publish **standard labour times** per job; dealers use them for booking and pricing.

## Service duration
**Stated in the brief.** Resources must be available "for the entire service duration". Where the duration comes from is not stated.

**General domain knowledge.**
- Usually the standard labour time of the job, sometimes adjusted per model or engine.
- Workshops often add buffer time for vehicle handover and clean-up.
- Bookings usually use a fixed grid (for example 15 or 30 minutes).
- Rule: the appointment occupies its bay and technician from start to start + duration.

## Service bay
**Stated in the brief.** "ServiceBay" must be available "for the entire service duration". The Appointment associates "the service bay".

**General domain knowledge.**
- A physical workspace in the workshop, usually with a vehicle lift (ramp).
- Bays can be specialised: alignment rig, MOT test lane, EV bay with high-voltage isolation equipment, heavy vehicle lift. Some jobs can only use some bays.
- Belongs to exactly one dealership.
- Rule: one vehicle per bay at a time.

## Technician
**Stated in the brief.** A "qualified Technician" must be available "for the entire service duration". The Appointment associates "the technician".

**General domain knowledge.**
- The mechanic who does the work. Often graded: apprentice, technician, master technician.
- Works fixed shifts, with breaks, holidays, sick leave and training days.
- Usually employed at one dealership.
- Rule: one job at a time. Some workshops let one technician cover several short jobs, but the simple model is one at a time.

## Technician skill / qualification
**Stated in the brief.** The technician must be "qualified". The term is not defined.

**General domain knowledge.**
- Brand certifications from manufacturer training, and industry certifications such as EV high-voltage levels (for example IMI levels in the UK) or air-con refrigerant handling.
- Usually modelled as a skill set per technician, with each service type requiring one or more skills. Sometimes a minimum level is required.
- Rule: a technician without the required qualification must not do the job. For EV high-voltage work this is a **safety** rule, not a preference.

## Appointment
**Stated in the brief.** On success, a "persistent Appointment record associating the customer, vehicle, technician, and service bay" is created. The brief describes a "request" step and a "confirming" step.

**General domain knowledge.**
- Typical attributes: reference number, dealership, customer, vehicle, service type, start, end, assigned technician, assigned bay, status, notes, created time.
- Typical lifecycle: requested → confirmed → checked in → in progress → completed. Side paths: cancelled, rescheduled, no-show.
- Often customers drop the vehicle off for the day and the workshop schedules the bay and technician time internally. The brief asks for a booking with a fixed bay and technician for the service interval.

## Availability
**Stated in the brief.** "Real-Time Availability Check: Before confirming, check for the availability of both a ServiceBay and a qualified Technician for the entire service duration."

**General domain knowledge.**
- A resource is available for an interval when it is in working time, not blocked (absence, maintenance) and not already used by an overlapping appointment.
- Overlap test for intervals [a1, a2) and [b1, b2): `a1 < b2 AND b1 < a2`.
- "Real-time" in booking systems means the check reads the current committed bookings at request time, not a cached or nightly-calculated plan.
- The hard part is **two bookings racing for the last slot**: the check and the reservation must act as one step.

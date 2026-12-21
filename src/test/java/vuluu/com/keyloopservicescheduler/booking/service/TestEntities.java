package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import vuluu.com.keyloopservicescheduler.domain.Appointment;
import vuluu.com.keyloopservicescheduler.domain.AppointmentStatus;
import vuluu.com.keyloopservicescheduler.domain.BayType;
import vuluu.com.keyloopservicescheduler.domain.Customer;
import vuluu.com.keyloopservicescheduler.domain.Dealership;
import vuluu.com.keyloopservicescheduler.domain.DealershipOpeningHours;
import vuluu.com.keyloopservicescheduler.domain.ServiceBay;
import vuluu.com.keyloopservicescheduler.domain.ServiceType;
import vuluu.com.keyloopservicescheduler.domain.Skill;
import vuluu.com.keyloopservicescheduler.domain.Technician;
import vuluu.com.keyloopservicescheduler.domain.Vehicle;

/** In-memory entities for unit tests (no database). */
final class TestEntities {

  private TestEntities() {
  }

  static Dealership dealership(long id, String name, String zone) {
    Dealership d = new Dealership();
    d.setId(id);
    d.setName(name);
    d.setTimeZone(zone);
    return d;
  }

  static Skill skill(long id, String code) {
    Skill s = new Skill();
    s.setId(id);
    s.setCode(code);
    s.setName(code);
    return s;
  }

  static ServiceType serviceType(long id, String code, int minutes, Skill skill, BayType bayType) {
    ServiceType t = new ServiceType();
    t.setId(id);
    t.setCode(code);
    t.setName(code + " name");
    t.setDefaultDurationMinutes(minutes);
    t.setRequiredSkill(skill);
    t.setRequiredBayType(bayType);
    return t;
  }

  static Customer customer(long id, String name) {
    Customer c = new Customer();
    c.setId(id);
    c.setFullName(name);
    return c;
  }

  static Vehicle vehicle(long id, Customer owner) {
    Vehicle v = new Vehicle();
    v.setId(id);
    v.setVin("WVWZZZ1JZXW00000" + (id % 10));
    v.setOwner(owner);
    v.setMake("VW");
    v.setModel("Golf");
    return v;
  }

  static Technician technician(long id, Dealership dealership) {
    Technician t = new Technician();
    t.setId(id);
    t.setDealership(dealership);
    t.setName("Tech " + id);
    return t;
  }

  static ServiceBay bay(long id, Dealership dealership, BayType type) {
    ServiceBay b = new ServiceBay();
    b.setId(id);
    b.setDealership(dealership);
    b.setName("Bay " + id);
    b.setBayType(type);
    return b;
  }

  static DealershipOpeningHours hours(Dealership d, DayOfWeek day, String opens, String closes) {
    DealershipOpeningHours h = new DealershipOpeningHours();
    h.setDealership(d);
    h.setDayOfWeek(day);
    h.setOpens(LocalTime.parse(opens));
    h.setCloses(LocalTime.parse(closes));
    return h;
  }

  static Appointment appointment(long id, Dealership d, ServiceType type, Vehicle v, Technician t, ServiceBay b,
      String start, String end) {
    Appointment a = new Appointment();
    a.setId(id);
    a.setDealership(d);
    a.setServiceType(type);
    a.setVehicle(v);
    a.setCustomer(v.getOwner());
    a.setTechnician(t);
    a.setServiceBay(b);
    a.setStartAt(Instant.parse(start));
    a.setEndAt(Instant.parse(end));
    a.setStatus(AppointmentStatus.CONFIRMED);
    a.setCreatedAt(Instant.parse("2027-01-04T00:00:00Z"));
    return a;
  }
}

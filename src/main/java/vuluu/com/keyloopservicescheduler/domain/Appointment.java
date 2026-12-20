package vuluu.com.keyloopservicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A confirmed (or later cancelled) booking of one technician and one service bay for one
 * vehicle over the half-open interval [startAt, endAt). The database exclusion constraints
 * guarantee that no technician, bay or vehicle is in two overlapping CONFIRMED appointments.
 */
@Entity
@Table(name = "appointment")
public class Appointment {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "dealership_id", nullable = false)
  private Dealership dealership;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "customer_id", nullable = false)
  private Customer customer;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "vehicle_id", nullable = false)
  private Vehicle vehicle;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "service_type_id", nullable = false)
  private ServiceType serviceType;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "technician_id", nullable = false)
  private Technician technician;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "service_bay_id", nullable = false)
  private ServiceBay serviceBay;

  @Column(name = "start_at", nullable = false)
  private Instant startAt;

  /** Snapshot of start + duration at booking time; later duration changes do not move it (OQ-4). */
  @Column(name = "end_at", nullable = false)
  private Instant endAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private AppointmentStatus status;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "cancelled_at")
  private Instant cancelledAt;

  protected Appointment() {
  }

  public static Appointment confirmed(
      Dealership dealership,
      Customer customer,
      Vehicle vehicle,
      ServiceType serviceType,
      Technician technician,
      ServiceBay serviceBay,
      Instant startAt,
      Instant endAt,
      Instant now) {
    Appointment a = new Appointment();
    a.dealership = dealership;
    a.customer = customer;
    a.vehicle = vehicle;
    a.serviceType = serviceType;
    a.technician = technician;
    a.serviceBay = serviceBay;
    a.startAt = startAt;
    a.endAt = endAt;
    a.status = AppointmentStatus.CONFIRMED;
    a.createdAt = now;
    return a;
  }

  /** Marks the appointment cancelled. Callers check the business rules first (OQ-19). */
  public void cancel(Instant now) {
    this.status = AppointmentStatus.CANCELLED;
    this.cancelledAt = now;
  }

  public boolean isCancelled() {
    return status == AppointmentStatus.CANCELLED;
  }

  public Long getId() {
    return id;
  }

  public Dealership getDealership() {
    return dealership;
  }

  public Customer getCustomer() {
    return customer;
  }

  public Vehicle getVehicle() {
    return vehicle;
  }

  public ServiceType getServiceType() {
    return serviceType;
  }

  public Technician getTechnician() {
    return technician;
  }

  public ServiceBay getServiceBay() {
    return serviceBay;
  }

  public Instant getStartAt() {
    return startAt;
  }

  public Instant getEndAt() {
    return endAt;
  }

  public AppointmentStatus getStatus() {
    return status;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getCancelledAt() {
    return cancelledAt;
  }
}

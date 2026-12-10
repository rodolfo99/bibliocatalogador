package org.biblioframe.services;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/services/facilities")
@PreAuthorize("hasAnyRole('ADMIN','SERVICES')")
public class FacilityController {
  private final Db db;

  public FacilityController(Db db) {
    this.db = db;
  }

  @GetMapping("/resources")
  public Object resources() {
    return db.list(
        "SELECT r.*,l.name AS library FROM service_resource r JOIN library l ON l.id=r.library_id"
            + " ORDER BY r.name",
        p());
  }

  public record Resource(
      @NotNull UUID libraryId,
      @NotBlank @Size(max = 200) String name,
      @NotNull @Pattern(regexp = "COMPUTER|ROOM|EQUIPMENT") String kind,
      boolean active) {}

  @PostMapping("/resources")
  @Transactional
  public Object resource(@Valid @RequestBody Resource b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO service_resource(id,library_id,name,kind,active) VALUES (:id,:l,:n,:k,:a)",
        p("id", id, "l", b.libraryId(), "n", b.name(), "k", b.kind(), "a", b.active()));
    db.audit("SERVICE_RESOURCE_CREATED", id);
    return p("id", id);
  }

  @GetMapping("/bookings")
  public Object bookings() {
    return db.list(
        "SELECT b.*,r.name AS resource,p.full_name FROM service_booking b JOIN service_resource r"
            + " ON r.id=b.resource_id JOIN patron p ON p.id=b.patron_id ORDER BY b.starts_at DESC"
            + " LIMIT 500",
        p());
  }

  public record Booking(
      @NotNull UUID resourceId,
      @NotNull UUID patronId,
      @NotNull OffsetDateTime startsAt,
      @NotNull OffsetDateTime endsAt,
      @Size(max = 1000) String notes) {}

  @PostMapping("/bookings")
  @Transactional
  public Object book(@Valid @RequestBody Booking b) {
    Problem.require(
        b.endsAt().isAfter(b.startsAt())
            && Duration.between(b.startsAt(), b.endsAt()).toHours() <= 168,
        "La reserva debe durar hasta 7 días");
    var r =
        db.one("SELECT * FROM service_resource WHERE id=:id FOR UPDATE", p("id", b.resourceId()));
    Problem.require(Boolean.TRUE.equals(r.get("active")), "Recurso inactivo");
    Problem.require(
        db.count(
                "SELECT count(*) FROM patron WHERE id=:id AND active AND expires_on>=CURRENT_DATE",
                p("id", b.patronId()))
            == 1,
        "Lector inactivo o vencido");
    Problem.require(
        db.count(
                "SELECT count(*) FROM service_booking WHERE resource_id=:r AND status IN"
                    + " ('RESERVED','ACTIVE') AND starts_at<:e AND ends_at>:s",
                p("r", b.resourceId(), "s", b.startsAt(), "e", b.endsAt()))
            == 0,
        "El recurso ya está reservado en ese horario");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO service_booking(id,resource_id,patron_id,starts_at,ends_at,notes) VALUES"
            + " (:id,:r,:p,:s,:e,:n)",
        p(
            "id",
            id,
            "r",
            b.resourceId(),
            "p",
            b.patronId(),
            "s",
            b.startsAt(),
            "e",
            b.endsAt(),
            "n",
            b.notes() == null ? "" : b.notes()));
    db.audit("SERVICE_BOOKED", id);
    return p("id", id);
  }

  public record Change(@NotNull @Pattern(regexp = "ACTIVE|FINISHED|CANCELLED") String status) {}

  @PostMapping("/bookings/{id}/status")
  @Transactional
  public void change(@PathVariable UUID id, @Valid @RequestBody Change b) {
    var r = db.one("SELECT resource_id FROM service_booking WHERE id=:id", p("id", id));
    db.one("SELECT id FROM service_resource WHERE id=:id FOR UPDATE", p("id", r.get("resourceId")));
    var old =
        db.one("SELECT status FROM service_booking WHERE id=:id FOR UPDATE", p("id", id))
            .get("status");
    Problem.require(
        old.equals("RESERVED") && (b.status().equals("ACTIVE") || b.status().equals("CANCELLED"))
            || old.equals("ACTIVE") && b.status().equals("FINISHED"),
        "Transición no válida");
    if (b.status().equals("ACTIVE"))
      Problem.require(
          db.count(
                  "SELECT count(*) FROM service_booking WHERE resource_id=:r AND status='ACTIVE'"
                      + " AND id<>:id",
                  p("r", r.get("resourceId"), "id", id))
              == 0,
          "El recurso sigue en uso por otro lector");
    db.update("UPDATE service_booking SET status=:s WHERE id=:id", p("id", id, "s", b.status()));
    db.audit("SERVICE_" + b.status(), id);
  }
}

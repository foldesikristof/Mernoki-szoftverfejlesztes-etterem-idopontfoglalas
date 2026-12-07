package hu.ettermifoglalas;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class BookingController {

    private final RestaurantTableRepository tableRepository;
    private final ReservationRepository reservationRepository;
    private final OpeningHoursRepository openingHoursRepository;
    private final ReservationLogRepository reservationLogRepository;

    public BookingController(RestaurantTableRepository tableRepository,
                             ReservationRepository reservationRepository,
                             OpeningHoursRepository openingHoursRepository,
                             ReservationLogRepository reservationLogRepository) {
        this.tableRepository = tableRepository;
        this.reservationRepository = reservationRepository;
        this.openingHoursRepository = openingHoursRepository;
        this.reservationLogRepository = reservationLogRepository;
    }

    @GetMapping("/tables")
    public List<RestaurantTable> getTables() {
        return tableRepository.findAllByOrderByTableNumberAsc();
    }

    @PostMapping("/tables")
    public ResponseEntity<?> createTable(@RequestBody RestaurantTable table) {
        RestaurantTable saved = tableRepository.save(table);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/tables/{id}")
    public ResponseEntity<?> updateTable(@PathVariable Long id, @RequestBody RestaurantTable updated) {
        return tableRepository.findById(id)
                .map(existing -> {
                    existing.setTableNumber(updated.getTableNumber());
                    existing.setCapacity(updated.getCapacity());
                    existing.setNearWindow(updated.isNearWindow());
                    existing.setAccessible(updated.isAccessible());
                    return ResponseEntity.ok(tableRepository.save(existing));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/tables/{id}")
    public ResponseEntity<?> deleteTable(@PathVariable Long id) {
        if (!tableRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }
        tableRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/reservations/{id}")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> deleteReservation(@PathVariable Long id) {
        var reservationOpt = reservationRepository.findById(id);
        if (reservationOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        Reservation reservation = reservationOpt.get();
        if (!"CANCELLED".equalsIgnoreCase(reservation.getStatus())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Csak CANCELLED állapotú foglalás törölhető."));
        }

        reservationLogRepository.deleteAll(
                reservationLogRepository.findAll().stream()
                        .filter(log -> log.getReservation() != null && id.equals(log.getReservation().getId()))
                        .toList()
        );

        reservationRepository.delete(reservation);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/opening-hours")
    public List<OpeningHours> getOpeningHours() {
        return openingHoursRepository.findAll();
    }


    public record ReservationRequest(
            String guestName,
            String email,
            String phone,
            String reservationDateTime,
            Integer guestCount,
            Long tableId,
            String specialRequests
    ) {}

    @GetMapping("/reservations")
    public List<Reservation> getReservations() {
        return reservationRepository.findAllByOrderByReservationDateTimeDesc();
    }

    @GetMapping("/reservation-logs")
    public List<ReservationLog> getReservationLogs() {
        return reservationLogRepository.findAllByOrderByChangedAtDesc();
    }

    @PostMapping("/reservations")
    public ResponseEntity<?> createReservation(@RequestBody ReservationRequest req) {
        if (req.tableId() == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "Válassz ki egy asztalt!"));
        }

        RestaurantTable table = tableRepository.findById(req.tableId()).orElse(null);
        if (table == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "A kiválasztott asztal nem található."));
        }

        if (req.guestCount() == null || req.guestCount() < 1) {
            return ResponseEntity.badRequest().body(Map.of("message", "Érvénytelen vendégszám."));
        }

        if (req.guestCount() > table.getCapacity()) {
            return ResponseEntity.badRequest().body(
                    Map.of("message", "Ez az asztal legfeljebb " + table.getCapacity() + " főre alkalmas.")
            );
        }


        LocalDateTime dateTime;

        try {
            dateTime = LocalDateTime.parse(req.reservationDateTime());
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(
                    Map.of("message", "Érvénytelen dátum vagy időpont.")
            );
        }

        LocalDateTime now = LocalDateTime.now()
                .withSecond(0).withNano(0);

        if (dateTime.isBefore(now)) {
            return ResponseEntity.badRequest().body(
                    Map.of("message", "Múltbeli időpontra nem lehet foglalni!")
            );
        }

        String dayName = dateTime.getDayOfWeek().name();
        LocalTime time = dateTime.toLocalTime();

        var hoursOpt =
                openingHoursRepository.findByDayOfWeekIgnoreCase(dayName);

        if (hoursOpt.isEmpty()) {
            return ResponseEntity.badRequest().body(
                    Map.of("message",
                            "Ehhez a naphoz nincs beállítva nyitvatartás.")
            );
        }

        OpeningHours oh = hoursOpt.get();

        if (oh.isClosed()) {
            return ResponseEntity.badRequest().body(
                    Map.of("message",
                            "A kiválasztott napon az étterem zárva tart!")
            );
        }

        if (time.isBefore(oh.getOpenTime()) ||
                !time.isBefore(oh.getCloseTime())) {

            return ResponseEntity.badRequest().body(
                    Map.of("message",
                            "Az étterem ebben az időpontban zárva tart! " +
                                    "Nyitvatartás: " + oh.getOpenTime() +
                                    " - " + oh.getCloseTime())
            );
        }

        boolean conflict = reservationRepository.findAll().stream()
                .filter(r -> r.getTable() != null && r.getTable().getId().equals(table.getId()))
                .filter(r -> !"CANCELLED".equalsIgnoreCase(r.getStatus()))
                .anyMatch(r -> r.getReservationDateTime().equals(dateTime));

        if (conflict) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Erre az asztalra és időpontra már van foglalás."));
        }

        Reservation reservation = new Reservation();
        reservation.setGuestName(req.guestName());
        reservation.setEmail(req.email());
        reservation.setPhone(req.phone());
        reservation.setReservationDateTime(dateTime);
        reservation.setGuestCount(req.guestCount());
        reservation.setTable(table);
        reservation.setStatus("PENDING");
        reservation.setSpecialRequests(req.specialRequests());

        Reservation saved = reservationRepository.save(reservation);

        ReservationLog log = new ReservationLog();
        log.setReservation(saved);
        log.setOldStatus(null);
        log.setNewStatus("PENDING");
        log.setChangedAt(LocalDateTime.now());
        log.setNote("Új foglalás létrehozva");
        reservationLogRepository.save(log);

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PatchMapping("/reservations/{id}/status")
    public ResponseEntity<?> updateStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        String newStatus = body.get("status");
        if (newStatus == null || newStatus.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Hiányzó állapot."));
        }
        return reservationRepository.findById(id)
                .map(r -> {
                    String oldStatus = r.getStatus();
                    r.setStatus(newStatus);
                    Reservation saved = reservationRepository.save(r);

                    ReservationLog log = new ReservationLog();
                    log.setReservation(saved);
                    log.setOldStatus(oldStatus);
                    log.setNewStatus(newStatus);
                    log.setChangedAt(LocalDateTime.now());
                    log.setNote("Állapot módosítva: " + oldStatus + " -> " + newStatus);
                    reservationLogRepository.save(log);

                    if ("CANCELLED".equalsIgnoreCase(newStatus)) {
                        System.out.println("ÉRTESÍTÉS (" + saved.getEmail() +
                                "): A(z) #" + saved.getId() +
                                " azonosítójú foglalás (" + saved.getGuestName() +
                                ", " + saved.getReservationDateTime() + ") le lett mondva.");
                    } else if ("CONFIRMED".equalsIgnoreCase(newStatus)) {
                        System.out.println("ÉRTESÍTÉS (" + saved.getEmail() +
                                "): A(z) #" + saved.getId() +
                                " azonosítójú foglalás (" + saved.getGuestName() +
                                ", " + saved.getReservationDateTime() + ") meg lett erősítve.");
                    }

                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
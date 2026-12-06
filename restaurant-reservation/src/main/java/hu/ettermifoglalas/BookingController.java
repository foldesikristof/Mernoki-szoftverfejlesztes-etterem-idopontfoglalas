package hu.ettermifoglalas;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class BookingController {

    private final RestaurantTableRepository tableRepository;
    private final ReservationRepository reservationRepository;

    public BookingController(RestaurantTableRepository tableRepository,
                             ReservationRepository reservationRepository) {
        this.tableRepository = tableRepository;
        this.reservationRepository = reservationRepository;
    }

    // --- ASZTALOK ---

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

    // --- FOGLALÁSOK ---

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

        LocalDateTime dateTime = LocalDateTime.parse(req.reservationDateTime());

        // Egyszerű ütközésvizsgálat ugyanarra az asztalra és időpontra (nem törölt foglalásoknál)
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
                    r.setStatus(newStatus);
                    return ResponseEntity.ok(reservationRepository.save(r));
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
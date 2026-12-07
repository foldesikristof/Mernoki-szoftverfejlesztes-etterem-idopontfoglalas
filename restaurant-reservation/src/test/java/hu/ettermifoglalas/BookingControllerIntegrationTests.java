
package hu.ettermifoglalas;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:reservationtest;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
@Transactional
class BookingControllerIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RestaurantTableRepository tableRepository;

    @Autowired
    private OpeningHoursRepository openingHoursRepository;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private ReservationLogRepository reservationLogRepository;

    private RestaurantTable testTable;
    private OpeningHours testOpeningHours;
    private LocalDate testDate;
    private LocalDateTime testDateTime;


    // =====================================================
    // TESZTKORNYEZET ELŐKÉSZÍTÉSE
    // =====================================================

    @BeforeEach
    void setUp() {

        // Tesztasztal létrehozása
        testTable = new RestaurantTable();
        testTable.setTableNumber(1);
        testTable.setCapacity(4);
        testTable.setNearWindow(false);
        testTable.setAccessible(false);

        testTable = tableRepository.save(testTable);

        // Jövőbeli tesztdátum
        testDate = LocalDate.now().plusDays(7);
        testDateTime = testDate.atTime(12, 0);

        // Nyitvatartás létrehozása a tesztnapra
        testOpeningHours = new OpeningHours();
        testOpeningHours.setDayOfWeek(
                testDate.getDayOfWeek().name()
        );
        testOpeningHours.setOpenTime(LocalTime.of(9, 0));
        testOpeningHours.setCloseTime(LocalTime.of(20, 0));
        testOpeningHours.setClosed(false);

        testOpeningHours =
                openingHoursRepository.save(testOpeningHours);
    }


    // =====================================================
    // 1. SIKERES FOGLALÁS
    // =====================================================

    @Test
    void sikeresFoglalasMentese() throws Exception {

        submitReservation(
                testDateTime.toString(),
                testTable.getId(),
                2
        ).andExpect(status().isCreated());

        // Foglalás bekerült az adatbázisba
        assertEquals(1, reservationRepository.count());

        Reservation saved =
                reservationRepository.findAll().get(0);

        assertEquals("Teszt Elek", saved.getGuestName());
        assertEquals(2, saved.getGuestCount());
        assertEquals(testTable.getId(), saved.getTable().getId());
        assertEquals("PENDING", saved.getStatus());

        // Foglalási napló is létrejött
        assertEquals(1, reservationLogRepository.count());
    }


    // =====================================================
    // 2. FOGLALÁS ASZTAL KIVÁLASZTÁSA NÉLKÜL
    // =====================================================

    @Test
    void asztalNelkulFoglalasElutasitasa() throws Exception {

        submitReservation(
                testDateTime.toString(),
                null,
                2
        ).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 3. NEM LÉTEZŐ ASZTAL
    // =====================================================

    @Test
    void nemLetezoAsztalraFoglalasElutasitasa() throws Exception {

        submitReservation(
                testDateTime.toString(),
                Long.MAX_VALUE,
                2
        ).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 4. HIÁNYZÓ VENDÉGSZÁM
    // =====================================================

    @Test
    void hianyzoVendegszamuFoglalasElutasitasa() throws Exception {

        submitReservation(
                testDateTime.toString(),
                testTable.getId(),
                null
        ).andExpect(status().isBadRequest());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 5. NULLA VENDÉG
    // =====================================================

    @Test
    void nullaVendegesFoglalasElutasitasa() throws Exception {

        submitReservation(
                testDateTime.toString(),
                testTable.getId(),
                0
        ).andExpect(status().isBadRequest());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 6. AZ ASZTAL KAPACITÁSÁNAK TÚLLÉPÉSE
    // =====================================================

    @Test
    void asztalKapacitasatMeghaladoFoglalasElutasitasa()
            throws Exception {

        submitReservation(
                testDateTime.toString(),
                testTable.getId(),
                5
        ).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 7. HIBÁS DÁTUMFORMÁTUM
    // =====================================================

    @Test
    void ervenytelenDatumuFoglalasElutasitasa()
            throws Exception {

        submitReservation(
                "hibas-datum",
                testTable.getId(),
                2
        ).andExpect(status().isBadRequest());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 8. MÚLTBELI IDŐPONT
    // =====================================================

    @Test
    void multbeliFoglalasElutasitasa() throws Exception {

        LocalDateTime pastDate =
                LocalDateTime.now()
                        .minusDays(1)
                        .withHour(12)
                        .withMinute(0)
                        .withSecond(0)
                        .withNano(0);

        submitReservation(
                pastDate.toString(),
                testTable.getId(),
                2
        ).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 9. NINCS BEÁLLÍTVA NYITVATARTÁS
    // =====================================================

    @Test
    void nyitvatartasNelkulFoglalasElutasitasa()
            throws Exception {

        LocalDateTime dateWithoutHours =
                testDate.plusDays(1).atTime(12, 0);

        submitReservation(
                dateWithoutHours.toString(),
                testTable.getId(),
                2
        ).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 10. ZÁRVA TARTÓ NAP
    // =====================================================

    @Test
    void zarvaTartoNapiFoglalasElutasitasa()
            throws Exception {

        testOpeningHours.setClosed(true);
        openingHoursRepository.save(testOpeningHours);

        submitReservation(
                testDateTime.toString(),
                testTable.getId(),
                2
        ).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 11. NYITÁS ELŐTTI FOGLALÁS
    // =====================================================

    @Test
    void nyitasElottiFoglalasElutasitasa() throws Exception {

        LocalDateTime beforeOpening =
                testDate.atTime(8, 59);

        submitReservation(
                beforeOpening.toString(),
                testTable.getId(),
                2
        ).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 12. FOGLALÁS PONTOSAN ZÁRÓRAKOR
    // =====================================================

    @Test
    void zarorakorTortenoFoglalasElutasitasa()
            throws Exception {

        LocalDateTime closingTime =
                testDate.atTime(20, 0);

        submitReservation(
                closingTime.toString(),
                testTable.getId(),
                2
        ).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0, reservationRepository.count());
    }


    // =====================================================
    // 13. MÁR LEFOGLALT ASZTAL
    // =====================================================

    @Test
    void marLefoglaltAsztalUjrafoglalasanakElutasitasa()
            throws Exception {

        createStoredReservation(
                testDateTime,
                "PENDING"
        );

        submitReservation(
                testDateTime.toString(),
                testTable.getId(),
                2
        ).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(1, reservationRepository.count());
    }


    // =====================================================
    // 14. LEMONDOTT FOGLALÁS UTÁNI ÚJRAFOGLALÁS
    // =====================================================

    @Test
    void lemondottFoglalasUjrafoglalastEnged()
            throws Exception {

        createStoredReservation(
                testDateTime,
                "CANCELLED"
        );

        submitReservation(
                testDateTime.toString(),
                testTable.getId(),
                2
        ).andExpect(status().isCreated());

        assertEquals(2, reservationRepository.count());
    }


    // =====================================================
    // 15. MÁSIK ASZTAL FOGLALÁSA AZONOS IDŐPONTBAN
    // =====================================================

    @Test
    void masikAsztalFoglalasaAzonosIdopontban()
            throws Exception {

        RestaurantTable secondTable = new RestaurantTable();
        secondTable.setTableNumber(2);
        secondTable.setCapacity(4);
        secondTable.setNearWindow(true);
        secondTable.setAccessible(false);

        secondTable = tableRepository.save(secondTable);

        // Első asztal már foglalt
        createStoredReservation(
                testDateTime,
                "PENDING"
        );

        // Második asztal ugyanabban az időpontban lefoglalható
        submitReservation(
                testDateTime.toString(),
                secondTable.getId(),
                2
        ).andExpect(status().isCreated());

        assertEquals(2, reservationRepository.count());
    }


    // =====================================================
    // 16. ASZTALOK ÉS NYITVATARTÁS LEKÉRDEZÉSE
    // =====================================================

    @Test
    void asztalokEsNyitvatartasLekerdezese()
            throws Exception {

        RestaurantTable secondTable = new RestaurantTable();
        secondTable.setTableNumber(2);
        secondTable.setCapacity(6);
        secondTable.setNearWindow(true);
        secondTable.setAccessible(true);

        tableRepository.save(secondTable);

        // Asztalok lekérése és rendezés ellenőrzése
        mockMvc.perform(get("/api/tables"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].tableNumber").value(1))
                .andExpect(jsonPath("$[1].tableNumber").value(2));

        // Nyitvatartás lekérése
        mockMvc.perform(get("/api/opening-hours"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].dayOfWeek")
                        .value(testDate.getDayOfWeek().name()));
    }


    // =====================================================
    // 17. ÚJ ASZTAL LÉTREHOZÁSA
    // =====================================================

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminAsztaltLetrehozhat() throws Exception {

        String requestBody = """
                {
                    "tableNumber": 2,
                    "capacity": 6,
                    "nearWindow": true,
                    "accessible": false
                }
                """;

        mockMvc.perform(post("/api/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tableNumber").value(2))
                .andExpect(jsonPath("$.capacity").value(6));

        assertEquals(2, tableRepository.count());
    }


    // =====================================================
    // 18. ASZTAL ADATAINAK MÓDOSÍTÁSA
    // =====================================================

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminAsztaltModosithat() throws Exception {

        String requestBody = """
                {
                    "tableNumber": 10,
                    "capacity": 6,
                    "nearWindow": true,
                    "accessible": true
                }
                """;

        mockMvc.perform(put("/api/tables/" + testTable.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tableNumber").value(10))
                .andExpect(jsonPath("$.capacity").value(6));

        RestaurantTable updated =
                tableRepository.findById(testTable.getId())
                        .orElseThrow();

        assertEquals(10, updated.getTableNumber());
        assertEquals(6, updated.getCapacity());
        assertTrue(updated.isNearWindow());
        assertTrue(updated.isAccessible());
    }


    // =====================================================
    // 19. ASZTAL TÖRLÉSE
    // =====================================================

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminAsztaltTorolhet() throws Exception {

        Long tableId = testTable.getId();

        mockMvc.perform(delete("/api/tables/" + tableId))
                .andExpect(status().isNoContent());

        tableRepository.flush();

        assertFalse(tableRepository.existsById(tableId));
    }


    // =====================================================
    // 20. FOGLALÁS ÁLLAPOTÁNAK MÓDOSÍTÁSA ÉS TÖRLÉSE
    // =====================================================

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminFoglalasAllapotatModositjaEsTorli()
            throws Exception {

        Reservation reservation = createStoredReservation(
                testDateTime,
                "PENDING"
        );

        Long reservationId = reservation.getId();

        // Aktív foglalást nem lehet törölni
        mockMvc.perform(delete(
                        "/api/reservations/" + reservationId
                ))
                .andExpect(status().isBadRequest());

        assertTrue(reservationRepository.existsById(reservationId));

        // Foglalás lemondása
        String statusBody = """
                {
                    "status": "CANCELLED"
                }
                """;

        mockMvc.perform(patch(
                        "/api/reservations/" + reservationId + "/status"
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(statusBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        Reservation cancelled =
                reservationRepository.findById(reservationId)
                        .orElseThrow();

        assertEquals("CANCELLED", cancelled.getStatus());

        // Állapotváltozás naplózása
        assertEquals(1, reservationLogRepository.count());

        // Lemondott foglalás törlése
        mockMvc.perform(delete(
                        "/api/reservations/" + reservationId
                ))
                .andExpect(status().isNoContent());

        reservationRepository.flush();
        reservationLogRepository.flush();

        assertFalse(reservationRepository.existsById(reservationId));

        // A kapcsolódó naplóbejegyzések is törlődtek
        assertEquals(0, reservationLogRepository.count());
    }


    // =====================================================
    // SEGÉDFÜGGVÉNYEK
    // =====================================================

    // Foglalási API kérés összeállítása és elküldése
    private ResultActions submitReservation(
            String dateTime,
            Long tableId,
            Integer guestCount
    ) throws Exception {

        String tableIdJson =
                tableId == null ? "null" : tableId.toString();

        String guestCountJson =
                guestCount == null ? "null" : guestCount.toString();

        String requestBody = """
                {
                    "guestName": "Teszt Elek",
                    "email": "teszt@example.com",
                    "phone": "+36301234567",
                    "reservationDateTime": "%s",
                    "guestCount": %s,
                    "tableId": %s,
                    "specialRequests": "Teszt foglalás"
                }
                """.formatted(
                dateTime,
                guestCountJson,
                tableIdJson
        );

        return mockMvc.perform(post("/api/reservations")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody));
    }


    // Előre létrehozott foglalás az adatbázisban
    private Reservation createStoredReservation(
            LocalDateTime dateTime,
            String status
    ) {

        Reservation reservation = new Reservation();

        reservation.setGuestName("Korábbi Teszt Elek");
        reservation.setEmail("korabbi@example.com");
        reservation.setPhone("+36301111111");
        reservation.setReservationDateTime(dateTime);
        reservation.setGuestCount(2);
        reservation.setTable(testTable);
        reservation.setStatus(status);
        reservation.setSpecialRequests("Előre létrehozott tesztfoglalás");

        return reservationRepository.save(reservation);
    }

}

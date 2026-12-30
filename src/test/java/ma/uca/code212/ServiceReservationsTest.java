package ma.uca.code212;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class ServiceReservationsTest {
    private final ServiceReservations service = new ServiceReservations();
    private final LocalDateTime debut = LocalDateTime.of(2026, 12, 15, 9, 0);

    @Test
    void reservationValideApparaitDansLaListe() {
        var reservation = service.reserver("CAM-01", "Equipe A", debut, debut.plusHours(1));
        assertEquals(1, service.lister().size());
        assertEquals(reservation, service.lister().get(0));
    }

    @Test
    void chevauchementPourLeMemeMaterielEstRefuse() {
        service.reserver("CAM-01", "Equipe A", debut, debut.plusHours(1));
        assertThrows(IllegalStateException.class, () ->
            service.reserver("CAM-01", "Equipe B", debut.plusMinutes(30), debut.plusHours(2)));
    }

    @Test
    void creneauxAdjacentsSontAutorises() {
        service.reserver("CAM-01", "Equipe A", debut, debut.plusHours(1));
        service.reserver("CAM-01", "Equipe B", debut.plusHours(1), debut.plusHours(2));
        assertEquals(2, service.lister().size());
    }

    @Test
    void materielsDistinctsPeuventEtreReservesEnMemeTemps() {
        service.reserver("CAM-01", "Equipe A", debut, debut.plusHours(1));
        service.reserver("VR-01", "Equipe B", debut, debut.plusHours(1));
        assertEquals(2, service.lister().size());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "créneaux identiques, 0, 60",
        "nouveau créneau englobant, -30, 90",
        "nouveau créneau inclus, 15, 45",
        "chevauchement partiel par le début, -30, 30"
    })
    void refuseLesAutresChevauchements(String scenario, int debutMinutes, int finMinutes) {
        var existante = service.reserver("CAM-01", "Equipe A", debut, debut.plusHours(1));

        assertThrows(IllegalStateException.class, () ->
            service.reserver("CAM-01", "Equipe B", debut.plusMinutes(debutMinutes), debut.plusMinutes(finMinutes)));
        assertEquals(java.util.List.of(existante), service.lister());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "créneau distinct avant, -90, -30",
        "créneau distinct après, 90, 150",
        "créneau adjacent avant, -60, 0"
    })
    void accepteLesAutresCreneauxSansChevauchement(String scenario, int debutMinutes, int finMinutes) {
        service.reserver("CAM-01", "Equipe A", debut, debut.plusHours(1));

        service.reserver("CAM-01", "Equipe B", debut.plusMinutes(debutMinutes), debut.plusMinutes(finMinutes));

        assertEquals(2, service.lister().size());
    }

    @Test
    void annulerLibereLeCreneau() {
        var reservation = service.reserver("CAM-01", "Equipe A", debut, debut.plusHours(1));
        assertTrue(service.annuler(reservation.id()));
        assertFalse(service.annuler(reservation.id()));
        assertDoesNotThrow(() -> service.reserver("CAM-01", "Equipe B", debut, debut.plusHours(1)));
    }

    @Test
    void refuseUnMaterielInconnu() {
        assertThrows(IllegalArgumentException.class, () ->
            service.reserver("INCONNU", "Equipe A", debut, debut.plusHours(1)));
    }

    @Test
    void refuseUnCreneauSansDuree() {
        assertThrows(IllegalArgumentException.class, () ->
            service.reserver("CAM-01", "Equipe A", debut, debut));
    }

    @Test
    void refuseUnDemandeurVide() {
        assertThrows(IllegalArgumentException.class, () ->
            service.reserver("CAM-01", " ", debut, debut.plusHours(1)));
    }
    @Test
    void listerParMaterielExclutLesAutresMateriels() {
    service.reserver("CAM-01", "Equipe A",
            debut, debut.plusHours(1));

    service.reserver("VR-01", "Equipe B",
            debut, debut.plusHours(1));

    var resultat = service.listerParMateriel("CAM-01");

    assertEquals(1, resultat.size());
    assertEquals("CAM-01", resultat.get(0).materiel());
    }
   @Test
    // Test that fonctionne
   void listerParMaterielRetourneUneListeVideSiAucuneReservation() {
    var resultat = service.listerParMateriel("CAM-01");
    assertNotNull(resultat);
    assertTrue(resultat.isEmpty());
    }
}

package ma.uca.code212;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReservationLimitesTest {
    private final ServiceReservations service = new ServiceReservations();
    private final LocalDateTime debut = LocalDateTime.of(2026, 12, 15, 9, 0);

    @Test
    void codeNullRefuse() {
        assertThrows(IllegalArgumentException.class,
            () -> service.reserver(null, "A", debut, debut.plusHours(1)));
    }

    @Test
    void demandeurNullRefuse() {
        assertThrows(IllegalArgumentException.class,
            () -> service.reserver("CAM-01", null, debut, debut.plusHours(1)));
    }

    @Test
    void creneauAnterieurAdjacentAccepte() {
        service.reserver("CAM-01", "A", debut, debut.plusHours(1));
        service.reserver("CAM-01", "B", debut.minusHours(1), debut);
        assertEquals(2, service.lister().size());
    }

    @Test
    void conflitEnglobantNeConsommePasIdentifiant() {
        var premiere = service.reserver("CAM-01", "A", debut, debut.plusHours(1));
        assertThrows(IllegalStateException.class,
            () -> service.reserver("CAM-01", "B", debut.minusHours(1), debut.plusHours(2)));
        var suivante = service.reserver("CAM-01", "C", debut.plusHours(2), debut.plusHours(3));
        assertEquals(premiere.id() + 1, suivante.id());
        assertEquals(2, service.lister().size());
    }

    @Test
    void annulerConserveLesAutresReservations() {
        var premiere = service.reserver("CAM-01", "A", debut, debut.plusHours(1));
        var seconde = service.reserver("VR-01", "B", debut, debut.plusHours(1));
        assertTrue(service.annuler(seconde.id()));
        assertEquals(java.util.List.of(premiere), service.lister());
    }

}

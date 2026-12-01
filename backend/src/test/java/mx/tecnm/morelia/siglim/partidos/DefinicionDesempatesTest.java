package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.partidos.DefinicionDesempates.Enfrentamiento;
import mx.tecnm.morelia.siglim.partidos.DefinicionDesempates.Estadistica;
import mx.tecnm.morelia.siglim.partidos.DefinicionDesempates.Puntuacion;
import mx.tecnm.morelia.siglim.temporadas.CriterioDesempate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Criterio que definió cada empate, con el conjunto de desempates de
 * {@code supabase/pruebas/prueba_tabla.sql}: Zeta, Alfa y Beta ganan 1-0 en un ciclo (triple empate
 * total) y luego Beta y Alfa empatan 1-1.
 *
 * <p>Refs: H-18.1, RF-050, VAL-011, RN-023, DEC-27
 */
class DefinicionDesempatesTest {

    private static final UUID ZETA = UUID.fromString("61000000-0000-4000-8000-000000000001");
    private static final UUID ALFA = UUID.fromString("61000000-0000-4000-8000-000000000002");
    private static final UUID BETA = UUID.fromString("61000000-0000-4000-8000-000000000003");
    private static final List<CriterioDesempate> DEMO = List.of(CriterioDesempate.PUNTOS,
            CriterioDesempate.DIFERENCIA_GOLES, CriterioDesempate.GOLES_FAVOR, CriterioDesempate.ENFRENTAMIENTO_DIRECTO,
            CriterioDesempate.MENOS_EXPULSIONES, CriterioDesempate.SORTEO);
    private static final Puntuacion TRES_UNO_CERO = new Puntuacion(3, 1, 0);

    /** Zeta 1-0 Alfa, Alfa 1-0 Beta, Beta 1-0 Zeta. */
    private static final List<Enfrentamiento> CICLO = List.of(
            new Enfrentamiento(ZETA, ALFA, 1, 0), new Enfrentamiento(ALFA, BETA, 1, 0),
            new Enfrentamiento(BETA, ZETA, 1, 0));
    private static final List<Estadistica> TRIPLE_EMPATE = List.of(
            new Estadistica(ZETA, 3, 1, 1, 1, 0), new Estadistica(ALFA, 3, 1, 1, 1, 0),
            new Estadistica(BETA, 3, 1, 1, 1, 0));

    @Test
    @DisplayName("DEC-27: un triple empate total no lo define ningún criterio")
    void triplePersistente() {
        assertThat(DefinicionDesempates.calcular(DEMO, TRES_UNO_CERO, TRIPLE_EMPATE, Map.of(), CICLO)).isEmpty();
    }

    @Test
    @DisplayName("DEC-27: el sorteo registrado define el triple empate")
    void sorteoDefine() {
        Map<UUID, Integer> sorteo = Map.of(BETA, 1, ZETA, 2, ALFA, 3);

        assertThat(DefinicionDesempates.calcular(DEMO, TRES_UNO_CERO, TRIPLE_EMPATE, sorteo, CICLO))
                .containsOnly(Map.entry(BETA, CriterioDesempate.SORTEO), Map.entry(ZETA, CriterioDesempate.SORTEO),
                        Map.entry(ALFA, CriterioDesempate.SORTEO));
    }

    @Test
    @DisplayName("RF-050: el enfrentamiento directo separa a Alfa y Beta; Zeta no empató en puntos")
    void enfrentamientoDirecto() {
        List<Enfrentamiento> partidos = new java.util.ArrayList<>(CICLO);
        partidos.add(new Enfrentamiento(BETA, ALFA, 1, 1));
        List<Estadistica> estadisticas = List.of(
                new Estadistica(ALFA, 4, 1, 2, 2, 0), new Estadistica(BETA, 4, 1, 2, 2, 0),
                new Estadistica(ZETA, 3, 1, 1, 1, 0));

        assertThat(DefinicionDesempates.calcular(DEMO, TRES_UNO_CERO, estadisticas, Map.of(), partidos))
                .containsOnly(Map.entry(ALFA, CriterioDesempate.ENFRENTAMIENTO_DIRECTO),
                        Map.entry(BETA, CriterioDesempate.ENFRENTAMIENTO_DIRECTO));
    }

    @Test
    @DisplayName("RF-050: el primer criterio que separa define el empate y el resto sigue empatado")
    void separacionParcial() {
        List<Estadistica> estadisticas = List.of(
                new Estadistica(ZETA, 3, 1, 3, 1, 0), new Estadistica(ALFA, 3, 1, 1, 1, 0),
                new Estadistica(BETA, 3, 1, 1, 1, 0));

        assertThat(DefinicionDesempates.calcular(DEMO, TRES_UNO_CERO, estadisticas, Map.of(), List.of()))
                .as("Zeta se separa por diferencia; Alfa y Beta siguen empatados")
                .containsOnly(Map.entry(ZETA, CriterioDesempate.DIFERENCIA_GOLES));
    }

    @Test
    @DisplayName("RF-050: sigue el orden configurado, no el de demostración")
    void ordenConfigurado() {
        List<Estadistica> estadisticas = List.of(
                new Estadistica(ZETA, 3, 1, 3, 1, 2), new Estadistica(ALFA, 3, 1, 1, 1, 0));
        List<CriterioDesempate> expulsionesPrimero = List.of(CriterioDesempate.PUNTOS,
                CriterioDesempate.MENOS_EXPULSIONES, CriterioDesempate.DIFERENCIA_GOLES);

        assertThat(DefinicionDesempates.calcular(expulsionesPrimero, TRES_UNO_CERO, estadisticas, Map.of(), List.of()))
                .containsOnly(Map.entry(ZETA, CriterioDesempate.MENOS_EXPULSIONES),
                        Map.entry(ALFA, CriterioDesempate.MENOS_EXPULSIONES));
    }
}

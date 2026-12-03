package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.competencias.AvanceLlave.Equipos;
import mx.tecnm.morelia.siglim.competencias.AvanceLlave.Marcador;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reglas puras del avance de la liguilla: ganador por goles o penales y lugar A/B en la llave siguiente
 * por siembra (DEC-297, DEC-298).
 *
 * <p>Refs: B-25.2, RF-079, RF-080, DEC-293, DEC-297, DEC-298
 */
class AvanceLlaveTest {

    private static final UUID UNO = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID DOS = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final UUID TRES = UUID.fromString("00000000-0000-4000-8000-000000000003");
    private static final UUID CUATRO = UUID.fromString("00000000-0000-4000-8000-000000000004");
    private static final Map<UUID, Integer> SIEMBRAS = Map.of(UNO, 1, DOS, 2, TRES, 3, CUATRO, 4);

    @Test
    @DisplayName("RF-079: gana quien mete más goles, local o visitante")
    void ganadorPorGoles() {
        assertThat(AvanceLlave.ganador(new Marcador(2, 1, null, null), UNO, CUATRO)).isEqualTo(UNO);
        assertThat(AvanceLlave.ganador(new Marcador(0, 3, null, null), UNO, CUATRO)).isEqualTo(CUATRO);
        assertThat(AvanceLlave.porPenales(new Marcador(0, 3, null, null))).isFalse();
    }

    @Test
    @DisplayName("DEC-28 · RF-079: con empate gana quien mete más penales")
    void ganadorPorPenales() {
        assertThat(AvanceLlave.ganador(new Marcador(1, 1, 3, 4), UNO, CUATRO)).isEqualTo(CUATRO);
        assertThat(AvanceLlave.ganador(new Marcador(0, 0, 5, 4), UNO, CUATRO)).isEqualTo(UNO);
        assertThat(AvanceLlave.porPenales(new Marcador(1, 1, 3, 4))).isTrue();
    }

    @Test
    @DisplayName("RF-047: un empate sin penales o con penales empatados no tiene ganador")
    void empateSinGanador() {
        assertThatThrownBy(() -> AvanceLlave.ganador(new Marcador(1, 1, null, null), UNO, CUATRO))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> AvanceLlave.ganador(new Marcador(1, 1, 4, 4), UNO, CUATRO))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("DEC-297: el primer ganador queda en A de la llave siguiente vacía")
    void colocaProvisionalEnA() {
        assertThat(AvanceLlave.colocar(new Equipos(null, null), TRES, SIEMBRAS)).isEqualTo(new Equipos(TRES, null));
    }

    @Test
    @DisplayName("DEC-293 · DEC-297: con el segundo ganador, A es el de siembra menor (local)")
    void ordenaPorSiembra() {
        assertThat(AvanceLlave.colocar(new Equipos(TRES, null), UNO, SIEMBRAS)).isEqualTo(new Equipos(UNO, TRES));
        assertThat(AvanceLlave.colocar(new Equipos(DOS, null), CUATRO, SIEMBRAS)).isEqualTo(new Equipos(DOS, CUATRO));
        assertThat(AvanceLlave.colocar(new Equipos(null, TRES), DOS, SIEMBRAS)).isEqualTo(new Equipos(DOS, TRES));
    }

    @Test
    @DisplayName("DEC-297: no se coloca un tercer equipo en una llave completa")
    void llaveCompleta() {
        assertThatThrownBy(() -> AvanceLlave.colocar(new Equipos(UNO, DOS), TRES, SIEMBRAS))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("DEC-298: la corrección reemplaza al ganador anterior y reordena por siembra")
    void reemplazaYReordena() {
        // 3 estaba como A sobre 4; ahora avanza 1 en lugar de 4: 1 pasa a A.
        assertThat(AvanceLlave.reemplazar(new Equipos(TRES, CUATRO), CUATRO, UNO, SIEMBRAS))
                .isEqualTo(new Equipos(UNO, TRES));
        // Solo estaba el anterior (provisional en A): el nuevo ocupa su lugar.
        assertThat(AvanceLlave.reemplazar(new Equipos(CUATRO, null), CUATRO, UNO, SIEMBRAS))
                .isEqualTo(new Equipos(UNO, null));
        assertThatThrownBy(() -> AvanceLlave.reemplazar(new Equipos(UNO, DOS), CUATRO, TRES, SIEMBRAS))
                .isInstanceOf(IllegalStateException.class);
    }
}

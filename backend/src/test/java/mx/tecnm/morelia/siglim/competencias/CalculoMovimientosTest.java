package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import mx.tecnm.morelia.siglim.competencias.CalculoMovimientos.CategoriaMovimiento;
import mx.tecnm.morelia.siglim.competencias.CalculoMovimientos.EquipoEnTabla;
import mx.tecnm.morelia.siglim.competencias.CalculoMovimientos.Restricciones;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.MovimientoDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Cálculo puro de los ascensos y descensos de una categoría (DEC-312): tabla final, reglas configurables
 * y exclusiones de RN-052 con el siguiente elegible en su lugar.
 *
 * <p>Refs: B-24.1, RF-070, RF-071, RF-073, RN-034, RN-052, DEC-29, DEC-312
 */
class CalculoMovimientosTest {

    private static final ReferenciaDto PRIMERA = new ReferenciaDto(UUID.randomUUID(), "Primera");
    private static final ReferenciaDto SEGUNDA = new ReferenciaDto(UUID.randomUUID(), "Segunda");
    private static final ReferenciaDto TERCERA = new ReferenciaDto(UUID.randomUUID(), "Tercera");
    /** Seis equipos: el de índice i termina en el lugar i + 1. */
    private static final List<EquipoEnTabla> TABLA = IntStream.rangeClosed(1, 6)
            .mapToObj(i -> new EquipoEnTabla(new ReferenciaDto(UUID.randomUUID(), "Equipo " + i), i))
            .toList();

    private static UUID equipo(int lugar) {
        return TABLA.get(lugar - 1).equipo().id();
    }

    @Test
    @DisplayName("RF-073, DEC-29: con 2 y 2 [DEMO] suben los dos primeros y bajan los dos últimos")
    void dosYDos() {
        List<MovimientoDto> movimientos = CalculoMovimientos.calcular(
                new CategoriaMovimiento(SEGUNDA, PRIMERA, TERCERA), TABLA, Map.of(), 2, 2);

        assertThat(movimientos).extracting(m -> m.equipo().id(), MovimientoDto::tipo, m -> m.categoriaDestino().id(),
                        MovimientoDto::posicionFinal, MovimientoDto::excluido)
                .containsExactly(
                        tuple(equipo(1), TipoMovimiento.ASCENSO, PRIMERA.id(), 1, false),
                        tuple(equipo(2), TipoMovimiento.ASCENSO, PRIMERA.id(), 2, false),
                        tuple(equipo(5), TipoMovimiento.DESCENSO, TERCERA.id(), 5, false),
                        tuple(equipo(6), TipoMovimiento.DESCENSO, TERCERA.id(), 6, false));
        assertThat(movimientos).allSatisfy(m -> assertThat(m.categoriaOrigen()).isEqualTo(SEGUNDA));
    }

    @Test
    @DisplayName("RF-069: las reglas son configuración; con 1 y 3 sube uno y bajan tres")
    void reglasConfigurables() {
        List<MovimientoDto> movimientos = CalculoMovimientos.calcular(
                new CategoriaMovimiento(SEGUNDA, PRIMERA, TERCERA), TABLA, Map.of(), 1, 3);

        assertThat(movimientos).extracting(m -> m.equipo().id(), MovimientoDto::tipo).containsExactly(
                tuple(equipo(1), TipoMovimiento.ASCENSO),
                tuple(equipo(4), TipoMovimiento.DESCENSO),
                tuple(equipo(5), TipoMovimiento.DESCENSO),
                tuple(equipo(6), TipoMovimiento.DESCENSO));
    }

    @Test
    @DisplayName("RN-052: el excluido queda con todas sus causas y su lugar lo toma el siguiente elegible")
    void exclusionConSiguienteElegible() {
        Map<UUID, Restricciones> restricciones = Map.of(
                equipo(1), new Restricciones(true, false, false),
                equipo(2), new Restricciones(false, true, true));

        List<MovimientoDto> movimientos = CalculoMovimientos.calcular(
                new CategoriaMovimiento(SEGUNDA, PRIMERA, TERCERA), TABLA, restricciones, 2, 2);

        assertThat(movimientos).extracting(m -> m.equipo().id(), MovimientoDto::tipo, MovimientoDto::excluido,
                        MovimientoDto::motivoExclusion)
                .containsExactly(
                        tuple(equipo(1), TipoMovimiento.ASCENSO, true, "Tiene adeudos pendientes o vencidos"),
                        tuple(equipo(2), TipoMovimiento.ASCENSO, true,
                                "Tiene sanción de baja; Su club ya tiene equipo en Primera"),
                        tuple(equipo(3), TipoMovimiento.ASCENSO, false, null),
                        tuple(equipo(4), TipoMovimiento.ASCENSO, false, null),
                        tuple(equipo(5), TipoMovimiento.DESCENSO, false, null),
                        tuple(equipo(6), TipoMovimiento.DESCENSO, false, null));
    }

    @Test
    @DisplayName("RN-052 solo restringe el ascenso: un equipo con adeudos en la zona baja desciende")
    void restriccionesNoAfectanDescenso() {
        List<MovimientoDto> movimientos = CalculoMovimientos.calcular(
                new CategoriaMovimiento(SEGUNDA, null, TERCERA), TABLA,
                Map.of(equipo(6), new Restricciones(true, true, false)), 2, 2);

        assertThat(movimientos).extracting(m -> m.equipo().id(), MovimientoDto::tipo, MovimientoDto::excluido)
                .containsExactly(tuple(equipo(5), TipoMovimiento.DESCENSO, false),
                        tuple(equipo(6), TipoMovimiento.DESCENSO, false));
    }

    @Test
    @DisplayName("RF-069: sin categoría superior no hay ascensos y sin inferior no hay descensos")
    void sinAdyacentes() {
        assertThat(CalculoMovimientos.calcular(new CategoriaMovimiento(PRIMERA, null, SEGUNDA), TABLA, Map.of(), 2, 2))
                .extracting(MovimientoDto::tipo).containsOnly(TipoMovimiento.DESCENSO);
        assertThat(CalculoMovimientos.calcular(new CategoriaMovimiento(TERCERA, SEGUNDA, null), TABLA, Map.of(), 2, 2))
                .extracting(MovimientoDto::tipo).containsOnly(TipoMovimiento.ASCENSO);
    }

    @Test
    @DisplayName("Si nadie es elegible, todos quedan excluidos y no sube ninguno")
    void nadieElegible() {
        Map<UUID, Restricciones> todos = new HashMap<>();
        TABLA.forEach(fila -> todos.put(fila.equipo().id(), new Restricciones(true, false, false)));

        List<MovimientoDto> movimientos = CalculoMovimientos.calcular(
                new CategoriaMovimiento(SEGUNDA, PRIMERA, null), TABLA, todos, 2, 2);

        assertThat(movimientos).hasSize(6).allSatisfy(m -> assertThat(m.excluido()).isTrue());
    }

    @Test
    @DisplayName("Un grupo chico no repite equipos: quien asciende no también desciende")
    void grupoChico() {
        List<EquipoEnTabla> tres = TABLA.subList(0, 3);

        List<MovimientoDto> movimientos = CalculoMovimientos.calcular(
                new CategoriaMovimiento(SEGUNDA, PRIMERA, TERCERA), tres, Map.of(), 2, 2);

        assertThat(movimientos).extracting(m -> m.equipo().id(), MovimientoDto::tipo).containsExactly(
                tuple(equipo(1), TipoMovimiento.ASCENSO),
                tuple(equipo(2), TipoMovimiento.ASCENSO),
                tuple(equipo(3), TipoMovimiento.DESCENSO));
    }
}

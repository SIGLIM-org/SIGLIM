package mx.tecnm.morelia.siglim.competencias;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;

/**
 * Propuesta de ascensos y descensos de una temporada (convenciones de API §6.10, B-24.1).
 *
 * <p>Refs: B-24.1, RF-069 a RF-075, RN-034, RN-035, RN-052, DEC-29, DEC-312 a DEC-316
 *
 * @param reglas      la versión de los parámetros que produjo la propuesta (RF-075)
 * @param generadaPor quien la generó; nunca la resuelve. {@code nombre} es nulo si la sesión no ve su perfil
 * @param validadaPor quien la validó u observó; nulo mientras está {@code PROPUESTA}
 * @param observaciones motivo de la resolución; nulo mientras está {@code PROPUESTA}
 * @param movimientos por categoría (en el orden del catálogo), primero los ascensos y luego los descensos,
 *                    cada grupo por posición final; incluye los equipos excluidos por RN-052 con su motivo
 * @param categoriasOmitidas las categorías que mueven equipos pero no se calcularon, con su causa (DEC-316);
 *                    vacía si se calcularon todas
 */
public record PropuestaMovimientoDto(UUID id, ReferenciaDto temporada, EstadoPropuestaMovimiento estado,
                                     ReglasMovimientoDto reglas, ReferenciaDto generadaPor,
                                     OffsetDateTime generadaEn, ReferenciaDto validadaPor,
                                     OffsetDateTime validadaEn, String observaciones,
                                     List<MovimientoDto> movimientos,
                                     List<CategoriaOmitidaDto> categoriasOmitidas) {

    /**
     * Reglas de ascenso y descenso de una versión de los parámetros (RF-069, DEC-29). {@code esDemo}
     * indica valores de demostración [DEMO], que la interfaz rotula «No oficial» (DEC-65, DEC-72).
     */
    public record ReglasMovimientoDto(int version, boolean esDemo, int equiposAscienden, int equiposDescienden) {
    }

    /**
     * Un equipo que sube o baja, o que no sube por RN-052.
     *
     * @param posicionFinal   posición en la tabla final de su grupo (RF-070)
     * @param excluido        {@code true} si no asciende por adeudos, sanción de baja o club con equipo en la
     *                        categoría superior (RF-071, RN-052); su lugar lo toma el siguiente elegible
     * @param motivoExclusion las causas, separadas por «; »; nulo si no está excluido
     */
    public record MovimientoDto(ReferenciaDto equipo, TipoMovimiento tipo, ReferenciaDto categoriaOrigen,
                                ReferenciaDto categoriaDestino, int posicionFinal, boolean excluido,
                                String motivoExclusion) {
    }

    /**
     * Categoría que mueve equipos pero quedó fuera de la propuesta (DEC-316): varias categorías inferiores
     * ({@code RF-069}), cero o varios grupos o fase regular sin terminar ({@code RF-070}) o empates sin
     * sortear ({@code VAL-011}). Se incluye cuando se resuelva la causa y se genere otra propuesta.
     *
     * @param codigo el código del ERS de la causa
     * @param motivo la causa explicada
     */
    public record CategoriaOmitidaDto(ReferenciaDto categoria, String codigo, String motivo) {
    }
}

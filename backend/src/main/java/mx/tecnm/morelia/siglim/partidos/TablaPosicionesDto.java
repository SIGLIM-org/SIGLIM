package mx.tecnm.morelia.siglim.partidos;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.temporadas.CriterioDesempate;

/**
 * Tabla de posiciones interna del grupo (F-29): las filas de {@code calcular_tabla()} en su orden,
 * los parámetros vigentes con los que se calculó, el criterio que definió cada empate y los empates
 * que persisten después de todos los criterios.
 *
 * <p>{@code parametros} es {@code null} si la temporada todavía no tiene parámetros: entonces
 * {@code calcular_tabla()} no devuelve filas.
 *
 * <p>Refs: H-18.1, RF-049, RF-050, RF-053, RF-055, VAL-011, RN-022, DEC-27
 *
 * @param grupo             el grupo consultado
 * @param temporada         su temporada
 * @param categoria         su categoría
 * @param parametros        la versión vigente de los parámetros usada en el cálculo
 * @param filas             posiciones en el orden de {@code calcular_tabla()}; un empate total comparte
 *                          posición
 * @param empatesPendientes empates que siguen después de todos los criterios y se resuelven por sorteo
 */
public record TablaPosicionesDto(ReferenciaDto grupo, ReferenciaDto temporada, ReferenciaDto categoria,
                                 ParametrosTablaDto parametros, List<FilaTablaDto> filas,
                                 List<EmpatePendienteDto> empatesPendientes) {

    /**
     * Versión de los parámetros usada. {@code esDemo} indica valores de demostración, que la interfaz
     * rotula «No oficial» (DEC-65, DEC-72). {@code admiteSorteo} es {@code true} si {@code SORTEO}
     * está entre los criterios configurados: solo así un sorteo cambia la tabla.
     */
    public record ParametrosTablaDto(int version, boolean esDemo, int puntosVictoria, int puntosEmpate,
                                     int puntosDerrota, List<CriterioDesempate> criteriosDesempate,
                                     boolean admiteSorteo) {
    }

    /**
     * Fila de la tabla. PJ a puntos y expulsiones salen de resultados y cédulas oficiales (dato
     * oficial); {@code indicadores} agrupa lo derivado de ellos (indicador calculado, RF-055).
     *
     * @param definidoPor criterio que separó al equipo de los que tenían sus mismos puntos;
     *                    {@code null} si no empató en puntos o si el empate persiste
     * @param ordenSorteo lugar que le dio un sorteo registrado en el grupo, o {@code null}
     */
    public record FilaTablaDto(int posicion, ReferenciaDto equipo, int pj, int pg, int pe, int pp, int gf, int gc,
                               int dg, int puntos, int expulsiones, CriterioDesempate definidoPor,
                               Integer ordenSorteo, IndicadoresDto indicadores) {
    }

    /**
     * Indicadores calculados, que no son dato oficial (RF-055).
     *
     * @param efectividad porcentaje de los puntos posibles obtenidos, con un decimal; {@code null} sin
     *                    partidos jugados <b>[PROPUESTA]</b>
     */
    public record IndicadoresDto(BigDecimal efectividad) {
    }

    /** Equipos que comparten {@code posicion} después de todos los criterios y esperan sorteo. */
    public record EmpatePendienteDto(int posicion, List<ReferenciaDto> equipos) {

        /** Identificadores de los equipos empatados, en el orden de la tabla. */
        public List<UUID> equipoIds() {
            return equipos.stream().map(ReferenciaDto::id).toList();
        }
    }
}

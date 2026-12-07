package mx.tecnm.morelia.siglim.competencias;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;

/**
 * Liguilla de un grupo (convenciones de API §6.10): la fase guardada con su clasificación y todas sus
 * llaves o, si todavía no se genera, una vista previa y lo que impide generarla.
 *
 * <p>Sin fase, {@code clasificados} y la ronda 1 de {@code llaves} (con {@code id} nulo) son la vista
 * previa con la tabla vigente, solo si hay al menos N equipos y ningún empate en las posiciones 1 a N;
 * si no, van vacías. {@code bloqueos} lista todas las condiciones de DEC-292 que no se cumplen. Con
 * fase, todo es lo guardado y {@code bloqueos} va vacío. Desde B-25.2 cada llave trae su partido activo y
 * si se puede programar, y la fase trae campeón y subcampeón cuando concluye (DEC-299).
 *
 * <p>Refs: B-25.1, B-25.2, RF-076, RF-077, RF-078, RF-080, RF-081, DEC-28, DEC-291 a DEC-295, DEC-299
 *
 * @param parametros  sin fase, la versión vigente; con fase, la versión con la que se generó; {@code null}
 *                    si la temporada no tiene parámetros
 * @param fase        la liguilla guardada, o {@code null}
 * @param clasificados en orden de siembra
 * @param rondas      {@code log2(clasificados)}; 0 sin parámetros
 * @param llaves      por ronda y orden
 * @param bloqueos    condiciones no cumplidas para generar, en el orden en que se validan
 */
public record LiguillaDto(ReferenciaDto grupo, TemporadaDto temporada, ReferenciaDto categoria,
                          ParametrosLiguillaDto parametros, FaseDto fase, List<ClasificadoDto> clasificados,
                          int rondas, List<LlaveDto> llaves, List<BloqueoDto> bloqueos) {

    /** Identificador y nombre. */
    public record ReferenciaDto(UUID id, String nombre) {
    }

    /** Temporada del grupo con su estado: la liguilla se genera con la temporada {@code ACTIVA}. */
    public record TemporadaDto(UUID id, String nombre, EstadoTemporada estado) {
    }

    /**
     * Valores de la liguilla en una versión de los parámetros. {@code esDemo} rotula «No oficial» los
     * valores de demostración (DEC-65, DEC-72).
     *
     * @param formato {@code PARTIDO_UNICO} o {@code IDA_Y_VUELTA}
     */
    public record ParametrosLiguillaDto(int version, boolean esDemo, int clasificados, String formato,
                                        boolean empatePorPenales) {
    }

    /**
     * Fase final guardada. {@code campeon} y {@code subcampeon} los registra el avance al aprobar la cédula
     * de la final, que deja la fase {@code CONCLUIDA} (B-25.2, RF-081, DEC-297); nulos antes.
     *
     * @param configuradaPor quien la generó; {@code nombre} es nulo si la sesión no puede ver su perfil
     */
    public record FaseDto(UUID id, String estado, int parametrosVersion, ReferenciaDto configuradaPor,
                          OffsetDateTime creadaEn, ReferenciaDto campeon, ReferenciaDto subcampeon) {
    }

    /**
     * Equipo clasificado.
     *
     * @param siembra       lugar en la llave (1 = mejor); es la posición en la tabla (DEC-293)
     * @param posicionTabla posición en la tabla al generar (o en la vigente, en la vista previa)
     */
    public record ClasificadoDto(int siembra, int posicionTabla, ReferenciaDto equipo, int puntos) {
    }

    /**
     * Llave de eliminación. El equipo A es el mejor sembrado y juega de local (DEC-293).
     *
     * @param id               nulo en la vista previa
     * @param siguienteLlaveId llave a la que avanza el ganador; nulo en la final y en la vista previa
     * @param partido          el partido no cancelado de la llave, o nulo si no tiene (DEC-299)
     * @param programable      {@code true} si tiene sus dos equipos, no tiene partido activo ni ganador:
     *                         se puede registrar su partido con {@code llaveId} (DEC-296); {@code false}
     *                         en la vista previa
     */
    public record LlaveDto(UUID id, int ronda, int orden, EquipoLlaveDto equipoA, EquipoLlaveDto equipoB,
                           ReferenciaDto ganador, UUID siguienteLlaveId, PartidoLlaveDto partido,
                           boolean programable) {
    }

    /**
     * Partido de una llave con su resultado oficial vigente (DEC-299). Goles y penales son nulos si el
     * partido todavía no tiene resultado oficial; los penales también si no hubo.
     *
     * @param inicio  fecha y hora de inicio, en la zona de negocio
     * @param estado  estado del partido ({@code PROGRAMADO}, {@code EN_CURSO}, {@code FINALIZADO}…)
     * @param oficial {@code true} si tiene resultado oficial vigente
     */
    public record PartidoLlaveDto(UUID id, UUID jornadaId, int jornadaNumero, OffsetDateTime inicio,
                                  ReferenciaDto cancha, String estado, Integer golesLocal, Integer golesVisitante,
                                  Integer penalesLocal, Integer penalesVisitante, boolean oficial) {
    }

    /** Equipo de una llave con su siembra. */
    public record EquipoLlaveDto(UUID id, String nombre, Integer siembra) {
    }

    /**
     * Condición no cumplida para generar la liguilla.
     *
     * @param codigo  el mismo {@code codigo} con que responde el {@code POST}
     * @param mensaje qué falta y qué hacer, en español y sin códigos internos
     */
    public record BloqueoDto(String codigo, String mensaje) {
    }
}

package mx.tecnm.morelia.siglim.portal;

import java.time.OffsetDateTime;
import java.util.UUID;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;

/**
 * Partido o descanso de una jornada del calendario (RF-085, RF-037, DEC-276).
 *
 * <p>Un descanso ({@code descanso = true}) viene del calendario vigente del grupo, no de un partido:
 * {@code id} es el del emparejamiento, {@code equipoLocal} es el equipo que descansa y {@code inicio},
 * {@code cancha}, {@code sede}, {@code equipoVisitante}, {@code estado} y {@code resultado} son
 * {@code null}. {@code resultado} es el oficial vigente de un partido {@code FINALIZADO} (RF-083).
 *
 * <p>Refs: B-26.1, RF-037, RF-083, RF-085, DEC-276
 */
public record PartidoCalendarioDto(UUID id, boolean descanso, OffsetDateTime inicio, CanchaPublicaDto cancha,
                                   String sede, ReferenciaPublicaDto equipoLocal, ReferenciaPublicaDto equipoVisitante,
                                   EstadoPartido estado, ResultadoCalendarioDto resultado) {
}

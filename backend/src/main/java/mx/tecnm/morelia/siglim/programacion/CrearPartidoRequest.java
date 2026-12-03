package mx.tecnm.morelia.siglim.programacion;

import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Cuerpo de {@code POST /api/v1/jornadas/{id}/partidos}: registra un partido en la jornada
 * (RF-033, RF-036).
 *
 * <p>El estado inicial es {@code PROGRAMADO} y {@code finBloque} lo calcula la base con el bloque de
 * cancha de la categoría (DEC-25). Los conflictos duros los valida el servicio en H-12.2 y el trigger
 * {@code tg_partidos_programacion} es la última garantía.
 *
 * <p>Con {@code emparejamientoId} el alta asigna a mano un emparejamiento del calendario que quedó
 * sin partido (H-35.1, DEC-180): los equipos deben ser los del emparejamiento y el partido queda
 * ligado a él, así que la fila deja de aparecer como «sin asignar» en la vista por fecha.
 *
 * <p>Con {@code llaveId} el partido es el de una llave de la liguilla (B-25.2, DEC-296): la jornada debe
 * ser de la misma fase, la llave debe tener sus dos equipos y no tener ganador, el local es el equipo A
 * y el visitante el B, y la llave no puede tener otro partido no cancelado.
 *
 * <p>Refs: H-12.1, B-15.1, H-35.1, B-25.2, RF-033, RF-036, RF-080, RF-120, VAL-027, DEC-25, DEC-180, DEC-296
 *
 * @param equipoLocalId     equipo local, del grupo de la jornada
 * @param equipoVisitanteId equipo visitante, distinto del local y del grupo de la jornada
 * @param canchaId          cancha activa de la liga
 * @param inicio            fecha y hora de inicio
 * @param motivoAceptacion  motivo con el que se acepta una advertencia de localía (VAL-027,
 *                          convenciones de API §3.1); se guarda en {@code motivo_localia} y solo se
 *                          exige si el partido no respeta la localía (B-15.1, RF-120)
 * @param emparejamientoId  emparejamiento pendiente de la fecha de la jornada que este partido
 *                          asigna; opcional (H-35.1, DEC-180)
 * @param llaveId           llave de la liguilla que este partido decide; obligatoria en una jornada
 *                          de fase y prohibida en una de la fase regular (B-25.2, DEC-296)
 */
public record CrearPartidoRequest(
        @NotNull(message = "El equipo local es obligatorio")
        UUID equipoLocalId,
        @NotNull(message = "El equipo visitante es obligatorio")
        UUID equipoVisitanteId,
        @NotNull(message = "La cancha es obligatoria")
        UUID canchaId,
        @NotNull(message = "La fecha y hora de inicio son obligatorias")
        OffsetDateTime inicio,
        String motivoAceptacion,
        UUID emparejamientoId,
        UUID llaveId) {

    /** Partido sin motivo de localía: el caso común, cuando se respeta la localía. */
    public CrearPartidoRequest(UUID equipoLocalId, UUID equipoVisitanteId, UUID canchaId, OffsetDateTime inicio) {
        this(equipoLocalId, equipoVisitanteId, canchaId, inicio, null, null, null);
    }

    /** Partido manual, fuera del calendario, con el motivo de localía que se acepta. */
    public CrearPartidoRequest(UUID equipoLocalId, UUID equipoVisitanteId, UUID canchaId, OffsetDateTime inicio,
            String motivoAceptacion) {
        this(equipoLocalId, equipoVisitanteId, canchaId, inicio, motivoAceptacion, null, null);
    }

    /** Partido que asigna un emparejamiento del calendario (H-35.1), sin llave de liguilla. */
    public CrearPartidoRequest(UUID equipoLocalId, UUID equipoVisitanteId, UUID canchaId, OffsetDateTime inicio,
            String motivoAceptacion, UUID emparejamientoId) {
        this(equipoLocalId, equipoVisitanteId, canchaId, inicio, motivoAceptacion, emparejamientoId, null);
    }
}

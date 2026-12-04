package mx.tecnm.morelia.siglim.partidos.eventos;

import java.util.UUID;

/**
 * Evento de dominio que publica la finalización por resolución de un partido pendiente: el de un equipo dado
 * de baja que se otorga por default al rival (B-22.1, RF-132, DEC-32, DEC-302).
 *
 * <p>Se publica dentro de la transacción que resuelve el expediente, después de insertar el resultado por
 * default, finalizar el partido y auditar. Lo escuchan en la misma transacción la foto de la tabla por jornada
 * (B-16.1: el partido puede cerrar la jornada) y el avance de la liguilla (B-25.2: el partido puede decidir una
 * llave), igual que con {@link CedulaAprobada} (ADR-0006).
 *
 * <p>Refs: B-22.1, RF-132, RF-051, RF-080, DEC-32, DEC-302, ADR-0006
 *
 * @param ligaId      liga del partido
 * @param partidoId   partido que se finalizó
 * @param resultadoId resultado por default, vigente
 */
public record PartidoFinalizadoPorResolucion(UUID ligaId, UUID partidoId, UUID resultadoId) {
}

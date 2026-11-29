package mx.tecnm.morelia.siglim.partidos.eventos;

import java.util.UUID;

/**
 * Evento de dominio que publica la aprobación de la cédula y la oficialización de su resultado
 * (RF-048, RF-125, DEC-226).
 *
 * <p>Se publica dentro de la transacción de la aprobación, después de crear el resultado oficial y de
 * auditar. Lo escucharán el recálculo de la tabla (H-18) y la apertura de expedientes (H-27); hoy no hay
 * oyente. Así otros módulos reaccionan sin que este dependa de ellos (ADR-0006).
 *
 * <p>Refs: H-17.1, H-18, H-27, RF-048, RF-125, DEC-226, ADR-0006
 *
 * @param ligaId      liga de la cédula
 * @param cedulaId    cédula aprobada
 * @param partidoId   partido que pasó a {@code FINALIZADO}
 * @param resultadoId resultado oficial que se creó (versión vigente)
 * @param porComision {@code true} si la aprobó la Comisión de Arbitraje con el plazo vencido (RF-124)
 */
public record CedulaAprobada(UUID ligaId, UUID cedulaId, UUID partidoId, UUID resultadoId, boolean porComision) {
}

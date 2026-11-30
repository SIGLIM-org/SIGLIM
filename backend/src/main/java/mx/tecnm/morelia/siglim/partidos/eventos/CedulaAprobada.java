package mx.tecnm.morelia.siglim.partidos.eventos;

import java.util.UUID;

/**
 * Evento de dominio que publica la aprobación de la cédula y la oficialización de su resultado
 * (RF-048, RF-125, DEC-226).
 *
 * <p>Se publica dentro de la transacción de la aprobación, después de crear el resultado oficial y de
 * auditar. Lo escucha la apertura de expedientes ({@code disciplina}, H-27.1) en la misma transacción; el
 * recálculo de la tabla (H-18) lo escuchará después. Así otros módulos reaccionan sin que este dependa de
 * ellos (ADR-0006).
 *
 * <p>Refs: H-17.1, H-18, H-27.1, RF-048, RF-125, DEC-226, ADR-0006
 *
 * @param ligaId      liga de la cédula
 * @param cedulaId    cédula aprobada
 * @param partidoId   partido que pasó a {@code FINALIZADO}
 * @param resultadoId resultado oficial que se creó (versión vigente)
 * @param porComision {@code true} si la aprobó la Comisión de Arbitraje con el plazo vencido (RF-124)
 */
public record CedulaAprobada(UUID ligaId, UUID cedulaId, UUID partidoId, UUID resultadoId, boolean porComision) {
}

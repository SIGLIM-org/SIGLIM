package mx.tecnm.morelia.siglim.partidos.eventos;

import java.util.UUID;

/**
 * Evento de dominio que publica la devolución de la cédula al Capturista con observaciones (RF-123,
 * DEC-225).
 *
 * <p>Se publica dentro de la transacción de la devolución, después de auditar. Lo escucha
 * {@code notificaciones} para avisar al capturista (DEC-231), sin que este módulo dependa de
 * notificaciones (ADR-0006). No lleva las observaciones: son texto libre y se leen en la cédula
 * (RNF-012).
 *
 * <p>Refs: H-17.2, RF-123, RF-142, DEC-225, DEC-231, ADR-0006
 *
 * @param ligaId       liga de la cédula
 * @param cedulaId     cédula devuelta
 * @param partidoId    partido de la cédula, para el texto y el enlace del aviso
 * @param capturistaId perfil que capturó la cédula; la reapertura lo conserva (DEC-225)
 */
public record CedulaDevuelta(UUID ligaId, UUID cedulaId, UUID partidoId, UUID capturistaId) {
}

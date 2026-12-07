package mx.tecnm.morelia.siglim.partidos.eventos;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Evento de dominio que publica la tarea programada al marcar el plazo de validación de una cédula como
 * vencido (RF-124, DEC-227).
 *
 * <p>Se publica dentro de la transacción de la tarea, una vez por cédula marcada. Lo escucha
 * {@code notificaciones} para avisar a la Comisión de Arbitraje y al árbitro central (RF-124 «y
 * notificarla», DEC-230), sin que este módulo dependa de notificaciones (ADR-0006). La aprobación de la
 * Comisión, que también marca la columna (DEC-224), no lo publica: la cédula se oficializa en ese momento
 * y no hay nada que avisar.
 *
 * <p>Refs: H-17.2, RF-124, RF-142, DEC-227, DEC-230, ADR-0006
 *
 * @param ligaId       liga de la cédula
 * @param cedulaId     cédula marcada con el plazo vencido
 * @param partidoId    partido de la cédula, para el texto y el enlace del aviso
 * @param plazoVenceEn fin del plazo del árbitro que ya pasó
 */
public record CedulaPlazoVencido(UUID ligaId, UUID cedulaId, UUID partidoId, OffsetDateTime plazoVenceEn) {
}

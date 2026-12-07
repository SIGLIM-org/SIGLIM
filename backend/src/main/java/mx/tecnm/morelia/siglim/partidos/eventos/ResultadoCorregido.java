package mx.tecnm.morelia.siglim.partidos.eventos;

import java.util.UUID;

/**
 * Evento de dominio que publica la corrección de un resultado oficial por resolución (RF-052, DEC-298).
 *
 * <p>Se publica dentro de la transacción de {@code POST /partidos/{id}/resultados}, después de insertar la
 * versión nueva y de auditar. Lo escucha el avance de la liguilla ({@code competencias}, B-25.2) en la misma
 * transacción: si el ganador de la llave cambió, lo recalcula o rechaza la corrección, y entonces nada se
 * guarda. Así otros módulos reaccionan sin que este dependa de ellos (ADR-0006).
 *
 * <p>Refs: H-28.1, B-25.2, RF-052, RF-080, RF-081, DEC-298, ADR-0006
 *
 * @param ligaId      liga del partido
 * @param partidoId   partido cuyo resultado se corrigió
 * @param resultadoId versión nueva y vigente del resultado
 */
public record ResultadoCorregido(UUID ligaId, UUID partidoId, UUID resultadoId) {
}

package mx.tecnm.morelia.siglim.competencias;

/**
 * Cuerpo de {@code POST /api/v1/propuestas-movimiento/{id}/resolucion} (RF-074, DEC-314).
 *
 * <p>El motivo es obligatorio en las dos decisiones, de 10 a 500 caracteres ({@code 400 RN-021}): queda
 * en {@code observaciones} y en la auditoría. El servicio valida antes de que el trigger lo exija.
 *
 * @param decision validar u observar la propuesta
 * @param motivo   por qué se valida o qué se observa
 */
public record ResolverPropuestaMovimientoRequest(DecisionPropuestaMovimiento decision, String motivo) {
}

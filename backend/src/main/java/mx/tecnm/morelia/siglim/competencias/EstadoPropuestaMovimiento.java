package mx.tecnm.morelia.siglim.competencias;

/**
 * Estado de la propuesta de ascensos y descensos, igual que el enum {@code siglim.estado_propuesta}.
 *
 * <p>La única transición es {@code PROPUESTA → VALIDADA | OBSERVADA}, por un usuario distinto de quien la
 * generó y con motivo; la valida además {@code tg_propuestas_movimiento_transicion} (RF-074, DEC-314).
 *
 * <p>Refs: B-24.1, RF-073, RF-074, RN-035
 */
public enum EstadoPropuestaMovimiento {
    PROPUESTA,
    VALIDADA,
    OBSERVADA
}

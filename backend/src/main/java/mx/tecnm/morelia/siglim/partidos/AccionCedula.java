package mx.tecnm.morelia.siglim.partidos;

/**
 * Acción sobre la cédula que la sesión puede hacer ahora, según su estado, sus permisos y si es el
 * árbitro central vigente (DEC-222). La calcula el backend con las mismas reglas de las acciones para
 * que la pantalla no las repita.
 *
 * <p>Refs: H-17.1, RF-123, RF-124, VAL-021, DEC-222, DEC-223, DEC-225
 */
public enum AccionCedula {
    /** {@code POST /cedulas/{id}/aprobacion} como árbitro central vigente. */
    APROBAR,
    /** {@code POST /cedulas/{id}/devolucion} como árbitro central vigente. */
    DEVOLVER,
    /** {@code POST /cedulas/{id}/aprobacion} como Comisión de Arbitraje, con el plazo vencido (RF-124). */
    APROBAR_VENCIDA,
    /** {@code POST /cedulas/{id}/reapertura}, de {@code DEVUELTA} a {@code EN_CAPTURA}. */
    REABRIR
}

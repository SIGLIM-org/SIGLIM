package mx.tecnm.morelia.siglim.disciplina;

/**
 * Acción que la sesión puede hacer sobre el expediente en su estado actual, para que la interfaz (F-30,
 * F-31) muestre solo los botones válidos. No autoriza nada: el servicio vuelve a validar al ejecutarla.
 *
 * <p>Refs: H-27.2, RF-062
 */
public enum AccionExpediente {
    /** {@code ABIERTO → EN_REVISION} con {@code disciplina.expediente:RESOLVER}. */
    INICIAR_REVISION,
    /** {@code EN_REVISION → RESUELTO} con {@code disciplina.expediente:RESOLVER}. */
    RESOLVER
}

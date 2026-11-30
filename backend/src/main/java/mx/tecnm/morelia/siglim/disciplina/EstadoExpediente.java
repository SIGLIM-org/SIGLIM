package mx.tecnm.morelia.siglim.disciplina;

/**
 * Estados del expediente disciplinario ({@code siglim.estado_expediente}, ERS §4.3.4). El trigger
 * {@code tg_expedientes_estado} solo permite {@code ABIERTO → EN_REVISION → RESUELTO → (EN_RECURSO →)
 * CERRADO}.
 *
 * <p>Refs: H-27.2, RF-062
 */
public enum EstadoExpediente {
    ABIERTO,
    EN_REVISION,
    RESUELTO,
    EN_RECURSO,
    CERRADO
}

package mx.tecnm.morelia.siglim.disciplina;

/**
 * Estado del expediente disciplinario (ERS §4.3.4). Valores del enum {@code siglim.estado_expediente};
 * las transiciones las valida {@code tg_expedientes_estado}: {@code ABIERTO → EN_REVISION → RESUELTO →
 * (EN_RECURSO →) CERRADO}.
 *
 * <p>Refs: B-18.1, H-27.2, RF-059, RF-062
 */
public enum EstadoExpediente {
    ABIERTO,
    EN_REVISION,
    RESUELTO,
    EN_RECURSO,
    CERRADO
}

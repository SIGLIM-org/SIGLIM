package mx.tecnm.morelia.siglim.disciplina;

/**
 * Acción que la sesión puede hacer sobre la sanción en su estado actual, para que la interfaz (B-02,
 * UI-016) muestre solo los botones válidos. No autoriza nada: el servicio vuelve a validar al ejecutarla.
 *
 * <p>Refs: B-20.1, RF-068
 */
public enum AccionSancion {
    /**
     * Autorizar su difusión en el portal: sanción {@code VIGENTE} todavía no publicada, con
     * {@code disciplina.sancion:PUBLICAR}.
     */
    PUBLICAR
}

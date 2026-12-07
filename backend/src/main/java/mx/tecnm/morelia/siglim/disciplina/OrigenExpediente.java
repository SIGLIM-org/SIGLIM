package mx.tecnm.morelia.siglim.disciplina;

/**
 * Origen del expediente ({@code siglim.origen_expediente}): incidencia de una cédula aprobada (H-27.1),
 * artículo automático (RF-130, backlog) o apertura manual de la Comisión (RF-057).
 *
 * <p>Refs: H-27.1, H-27.2, RF-057
 */
public enum OrigenExpediente {
    INCIDENCIA,
    AUTOMATICO,
    MANUAL
}

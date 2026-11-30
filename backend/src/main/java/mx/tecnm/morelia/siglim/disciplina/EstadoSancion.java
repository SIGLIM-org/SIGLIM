package mx.tecnm.morelia.siglim.disciplina;

/**
 * Estados de la sanción ({@code siglim.estado_sancion}). Nace {@code VIGENTE} al resolver (RF-063); una
 * sanción vigente de suspensión o baja de un jugador bloquea su alineación (RF-064, RN-057).
 *
 * <p>Refs: H-27.2, RF-063, RF-064
 */
public enum EstadoSancion {
    VIGENTE,
    CUMPLIDA,
    REVOCADA
}

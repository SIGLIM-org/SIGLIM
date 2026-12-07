package mx.tecnm.morelia.siglim.portal;

/**
 * Jornada de un partido del portal: su número y si es de una fase final (liguilla).
 *
 * <p>Refs: H-19.1, RF-082, RF-083
 */
public record JornadaPublicaDto(int numero, boolean faseFinal) {
}

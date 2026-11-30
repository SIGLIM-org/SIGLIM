package mx.tecnm.morelia.siglim.portal;

/**
 * Cancha de un partido del portal. Solo el nombre: {@code v_publica_programacion} no expone su
 * identificador.
 *
 * <p>Refs: H-19.1, RF-082
 */
public record CanchaPublicaDto(String nombre) {
}

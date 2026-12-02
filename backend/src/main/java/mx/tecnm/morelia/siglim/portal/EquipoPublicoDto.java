package mx.tecnm.morelia.siglim.portal;

import java.util.UUID;

/**
 * Equipo de una temporada publicada, de {@code v_publica_equipos} (RF-088, DEC-279). {@code grupo}
 * siempre viene: todo equipo pertenece a un grupo.
 *
 * <p>Refs: B-26.1, RF-088, DEC-279
 */
public record EquipoPublicoDto(UUID id, String nombre, ReferenciaPublicaDto club, ReferenciaPublicaDto categoria,
                               ReferenciaPublicaDto grupo) {
}

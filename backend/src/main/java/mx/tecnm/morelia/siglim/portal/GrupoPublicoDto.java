package mx.tecnm.morelia.siglim.portal;

import java.util.UUID;

/**
 * Grupo de una categoría en la estructura pública de la temporada (DEC-247).
 *
 * <p>Refs: H-19.1, RF-089, DEC-247
 */
public record GrupoPublicoDto(UUID id, String nombre) {
}

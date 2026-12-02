package mx.tecnm.morelia.siglim.portal;

import java.util.UUID;

/**
 * Grupo del calendario con su categoría del catálogo (RF-085).
 *
 * <p>Refs: B-26.1, RF-085, DEC-276
 */
public record GrupoCalendarioDto(UUID id, String nombre, ReferenciaPublicaDto categoria) {
}

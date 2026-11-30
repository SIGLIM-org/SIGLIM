package mx.tecnm.morelia.siglim.portal;

import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.temporadas.TipoCategoria;

/**
 * Categoría de la temporada publicada con sus grupos por nombre (DEC-247). {@code id} es el de la
 * categoría del catálogo, el mismo que acepta el filtro {@code categoriaId}.
 *
 * <p>Refs: H-19.1, RF-089, DEC-247
 */
public record CategoriaPublicaDto(UUID id, String nombre, TipoCategoria tipo, int orden,
                                  List<GrupoPublicoDto> grupos) {
}

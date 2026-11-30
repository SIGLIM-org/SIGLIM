package mx.tecnm.morelia.siglim.portal;

import java.util.List;

/**
 * Respuesta de {@code GET /publico/grupos/{id}/tabla} (DEC-250): el contexto del grupo, si los
 * parámetros vigentes son de demostración (rótulo «no oficial») y las filas de la tabla.
 *
 * <p>Refs: H-19.1, RF-084, RN-022, DEC-250
 */
public record TablaPublicaDto(ReferenciaPublicaDto temporada, ReferenciaPublicaDto categoria,
                              ReferenciaPublicaDto grupo, boolean parametrosDemo, List<FilaTablaPublicaDto> filas) {
}

package mx.tecnm.morelia.siglim.portal;

import java.time.LocalDate;
import java.util.List;

/**
 * Respuesta de {@code GET /publico/programacion} (DEC-248): el rango de fechas que se aplicó
 * (inclusive, en la zona de la liga) y sus partidos publicados, sin los {@code CANCELADO}.
 *
 * <p>Refs: H-19.1, RF-082, RF-089, DEC-248
 */
public record ProgramacionPublicaDto(LocalDate desde, LocalDate hasta, List<PartidoPublicoDto> partidos) {
}

package mx.tecnm.morelia.siglim.portal;

import java.time.LocalDate;
import java.util.List;

/**
 * Respuesta de {@code GET /publico/resultados} (DEC-249): el rango de fechas que se aplicó
 * (inclusive, en la zona de la liga) y los resultados oficiales vigentes, del más reciente al más
 * antiguo.
 *
 * <p>Refs: H-19.1, RF-083, RF-089, DEC-249
 */
public record ResultadosPublicosDto(LocalDate desde, LocalDate hasta, List<ResultadoPublicoDto> resultados) {
}

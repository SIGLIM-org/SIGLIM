package mx.tecnm.morelia.siglim.reportes;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Respuesta de {@code GET /reportes/{rep}} (B-28.1): la misma forma tabular para los trece reportes,
 * para que la vista y la exportación sirvan para cualquiera (DEC-222).
 *
 * <p>Refs: B-28.1, RF-091, DEC-222
 *
 * @param codigo         {@code REP-xxx}
 * @param titulo         nombre del reporte en el ERS
 * @param filtros        filtros aplicados, tal como llegaron
 * @param columnas       clave y encabezado de cada columna, en orden
 * @param filas          una fila por renglón, con las claves de {@code columnas}
 * @param totalElementos filas que cumplen los filtros dentro del ámbito del usuario
 * @param pagina         página devuelta, desde 0
 * @param tamano         filas por página
 * @param generadoEn     momento en que se generó
 */
public record ReporteDto(String codigo, String titulo, Map<String, String> filtros, List<ColumnaDto> columnas,
        List<Map<String, Object>> filas, long totalElementos, int pagina, int tamano, OffsetDateTime generadoEn) {

    /** Clave y encabezado de una columna. */
    public record ColumnaDto(String clave, String titulo) {
    }
}

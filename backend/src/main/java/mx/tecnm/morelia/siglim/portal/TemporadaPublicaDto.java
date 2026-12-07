package mx.tecnm.morelia.siglim.portal;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;

/**
 * Respuesta de {@code GET /publico/temporada} (DEC-247): la temporada {@code ACTIVA} o, si no hay, la
 * {@code CERRADA} más reciente, con sus categorías por orden y sus grupos. {@code parametrosDemo}
 * indica si los parámetros vigentes son de demostración, para el rótulo «no oficial».
 * {@code fechaFin} se omite si la temporada no la tiene.
 *
 * <p>Refs: H-19.1, RF-089, DEC-247
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TemporadaPublicaDto(UUID id, String nombre, EstadoTemporada estado, LocalDate fechaInicio,
                                  LocalDate fechaFin, boolean parametrosDemo, List<CategoriaPublicaDto> categorias) {
}

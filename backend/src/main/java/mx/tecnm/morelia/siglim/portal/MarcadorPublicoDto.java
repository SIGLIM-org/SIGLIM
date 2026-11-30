package mx.tecnm.morelia.siglim.portal;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Marcador oficial de un partido. Los penales se omiten si no hubo tanda; {@code porDefault} marca
 * el resultado por no presentación (RF-083).
 *
 * <p>Refs: H-19.1, RF-083, DEC-249
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MarcadorPublicoDto(int golesLocal, int golesVisitante, Integer penalesLocal, Integer penalesVisitante,
                                 boolean porDefault) {
}

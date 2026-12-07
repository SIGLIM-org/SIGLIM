package mx.tecnm.morelia.siglim.portal;

import java.util.List;

/**
 * Calendario de un grupo publicado: todas sus jornadas {@code PUBLICADO}, de la fase regular primero y
 * por número, cada una con sus partidos por inicio y sus descansos al final (RF-085, DEC-276).
 *
 * <p>Refs: B-26.1, RF-085, DEC-276
 */
public record CalendarioPublicoDto(GrupoCalendarioDto grupo, List<JornadaCalendarioDto> jornadas) {

    public CalendarioPublicoDto {
        jornadas = List.copyOf(jornadas);
    }
}

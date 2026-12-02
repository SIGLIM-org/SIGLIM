package mx.tecnm.morelia.siglim.portal;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Jornada publicada del calendario (DEC-276). {@code fechaInicio} y {@code fechaFin} son el primer y el
 * último día entre los de su fecha de programación y los de sus partidos no cancelados, en la zona de la
 * liga; {@code null} si la jornada no tiene ni fecha ni partidos.
 *
 * <p>Refs: B-26.1, RF-085, DEC-276
 */
public record JornadaCalendarioDto(UUID id, int numero, boolean faseFinal, LocalDate fechaInicio, LocalDate fechaFin,
                                   List<PartidoCalendarioDto> partidos) {

    public JornadaCalendarioDto {
        partidos = List.copyOf(partidos);
    }
}

package mx.tecnm.morelia.siglim.portal;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.UUID;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;

/**
 * Partido de la programación publicada (DEC-248). {@code inicio} va en la zona de la liga;
 * {@code sede} se omite si la cancha no tiene sede.
 *
 * <p>Refs: H-19.1, RF-082, RF-089, DEC-248
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PartidoPublicoDto(UUID id, OffsetDateTime inicio, EstadoPartido estado, ReferenciaPublicaDto categoria,
                                ReferenciaPublicaDto grupo, JornadaPublicaDto jornada,
                                ReferenciaPublicaDto equipoLocal, ReferenciaPublicaDto equipoVisitante,
                                CanchaPublicaDto cancha, String sede) {
}

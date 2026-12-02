package mx.tecnm.morelia.siglim.portal;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Comunicado publicado completo (RF-086, DEC-277). Sin redactor ni aprobador.
 *
 * <p>Refs: B-26.1, RF-086, DEC-277
 */
public record ComunicadoPublicoDto(UUID id, String titulo, String cuerpo, OffsetDateTime publicadoEn) {
}

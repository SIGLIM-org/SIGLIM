package mx.tecnm.morelia.siglim.portal;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Comunicado publicado en la lista del portal (RF-086, DEC-277): {@code resumen} son, como máximo,
 * {@value PortalService#LARGO_RESUMEN} caracteres del cuerpo sin cortar palabras, con «…» si se recortó.
 * Sin redactor ni aprobador.
 *
 * <p>Refs: B-26.1, RF-086, DEC-277
 */
public record ComunicadoResumenDto(UUID id, String titulo, String resumen, OffsetDateTime publicadoEn) {
}

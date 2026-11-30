package mx.tecnm.morelia.siglim.portal;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Resultado oficial vigente de un partido (DEC-249). {@code corregido} es {@code version > 1}: el
 * resultado se corrigió por resolución (RF-052, H-28). {@code oficialDesde} es cuándo quedó vigente
 * esta versión. No incluye el origen del resultado.
 *
 * <p>Refs: H-19.1, RF-083, RF-089, DEC-249
 */
public record ResultadoPublicoDto(UUID partidoId, OffsetDateTime inicio, ReferenciaPublicaDto categoria,
                                  ReferenciaPublicaDto grupo, JornadaPublicaDto jornada,
                                  ReferenciaPublicaDto equipoLocal, ReferenciaPublicaDto equipoVisitante,
                                  MarcadorPublicoDto marcador, int version, boolean corregido,
                                  OffsetDateTime oficialDesde) {
}

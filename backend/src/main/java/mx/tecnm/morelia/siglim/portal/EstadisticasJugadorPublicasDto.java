package mx.tecnm.morelia.siglim.portal;

import java.util.List;

/**
 * {@code GET /publico/grupos/{id}/estadisticas-jugador} (DEC-273): el grupo publicado y solo los jugadores
 * con consentimiento de difusión, sin paginar, como la tabla del portal.
 *
 * <p>Refs: B-17.1, RF-054, RF-145
 */
public record EstadisticasJugadorPublicasDto(ReferenciaPublicaDto temporada, ReferenciaPublicaDto categoria,
                                             ReferenciaPublicaDto grupo, List<EstadisticaJugadorPublicaDto> jugadores) {
}

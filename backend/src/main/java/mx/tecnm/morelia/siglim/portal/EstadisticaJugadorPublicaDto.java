package mx.tecnm.morelia.siglim.portal;

/**
 * Estadísticas públicas de un jugador que dio consentimiento de difusión (RF-145, DEC-273): nombre y
 * primer apellido, sin identificadores de la persona ni del registro (RNF-012).
 *
 * <p>Refs: B-17.1, RF-054, RF-145
 */
public record EstadisticaJugadorPublicaDto(String jugador, ReferenciaPublicaDto equipo, int partidos, int goles,
                                           int autogoles, int tarjetasAmarillas, int tarjetasRojas) {
}

package mx.tecnm.morelia.siglim.partidos;

import java.util.UUID;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;

/**
 * Estadísticas de un jugador con un equipo en el grupo, desde las cédulas aprobadas (RF-054, DEC-272).
 * Son indicadores calculados, no un dato oficial de la tabla (RF-055).
 *
 * @param registroJugadorId registro del jugador en la temporada
 * @param personaId         persona del jugador
 * @param jugador           nombre completo
 * @param equipo            equipo con el que se alineó (puede ser el de la categoría superior de su club)
 * @param partidos          partidos jugados: titular, o suplente que entró en una sustitución
 * @param goles             goles anotados (sin autogoles)
 * @param autogoles         goles en propia puerta, aparte
 */
public record EstadisticaJugadorDto(UUID registroJugadorId, UUID personaId, String jugador, ReferenciaDto equipo,
                                    int partidos, int goles, int autogoles, int tarjetasAmarillas,
                                    int tarjetasRojas) {
}

package mx.tecnm.morelia.siglim.partidos;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Lecturas de los efectos automáticos de una resolución sobre los partidos (B-22.1, RF-131, RF-132). Bloquea los
 * partidos que va a cambiar ({@code FOR UPDATE OF p}) para que una cédula o una corrección simultánea espere.
 */
@Repository
class EfectosResolucionRepository {

    private final JdbcClient jdbc;

    EfectosResolucionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Partidos pendientes del equipo en la temporada ({@code PROGRAMADO}, {@code REPROGRAMADO} o
     * {@code SUSPENDIDO}), por fecha. {@code EN_CURSO} no entra: su cédula ya está en captura y la decide el
     * árbitro [PROPUESTA] DEC-302.
     */
    List<PartidoAfectado> pendientes(UUID ligaId, UUID temporadaId, UUID equipoId) {
        return jdbc.sql("""
                        SELECT p.id, p.estado, p.equipo_local_id, el.nombre AS local, p.equipo_visitante_id,
                               ev.nombre AS visitante
                          FROM partidos p
                          JOIN jornadas j ON j.id = p.jornada_id
                          JOIN grupos g ON g.id = j.grupo_id
                          JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                          JOIN temporadas t ON t.id = ct.temporada_id
                          JOIN equipos el ON el.id = p.equipo_local_id
                          JOIN equipos ev ON ev.id = p.equipo_visitante_id
                         WHERE t.liga_id = :liga AND t.id = :temporada
                           AND :equipo IN (p.equipo_local_id, p.equipo_visitante_id)
                           AND p.estado IN ('PROGRAMADO', 'REPROGRAMADO', 'SUSPENDIDO')
                         ORDER BY p.inicio, p.id
                           FOR UPDATE OF p
                        """)
                .param("liga", ligaId)
                .param("temporada", temporadaId)
                .param("equipo", equipoId)
                .query((fila, numero) -> new PartidoAfectado(fila.getObject("id", UUID.class),
                        EstadoPartido.valueOf(fila.getString("estado")), fila.getObject("equipo_local_id", UUID.class),
                        fila.getString("local"), fila.getObject("equipo_visitante_id", UUID.class),
                        fila.getString("visitante"), null, null, null))
                .list();
    }

    /**
     * Partidos {@code FINALIZADO} de la temporada en los que la persona estuvo en la alineación de la cédula
     * aprobada, con el equipo por el que se alineó y el resultado vigente, por fecha (RF-131, DEC-302).
     */
    List<PartidoAfectado> alineadaEn(UUID ligaId, UUID temporadaId, UUID personaId) {
        return jdbc.sql("""
                        SELECT DISTINCT ON (p.id) p.id, p.estado, p.inicio, p.equipo_local_id, el.nombre AS local,
                               p.equipo_visitante_id, ev.nombre AS visitante, al.equipo_id AS alineado_por,
                               r.goles_local, r.goles_visitante
                          FROM alineaciones al
                          JOIN registros_jugador rj ON rj.id = al.registro_jugador_id
                          JOIN cedulas c ON c.id = al.cedula_id AND c.estado = 'APROBADA'
                          JOIN partidos p ON p.id = c.partido_id AND p.estado = 'FINALIZADO'
                          JOIN resultados r ON r.partido_id = p.id AND r.vigente
                          JOIN jornadas j ON j.id = p.jornada_id
                          JOIN grupos g ON g.id = j.grupo_id
                          JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                          JOIN temporadas t ON t.id = ct.temporada_id
                          JOIN equipos el ON el.id = p.equipo_local_id
                          JOIN equipos ev ON ev.id = p.equipo_visitante_id
                         WHERE t.liga_id = :liga AND t.id = :temporada AND rj.persona_id = :persona
                         ORDER BY p.id
                        """)
                .param("liga", ligaId)
                .param("temporada", temporadaId)
                .param("persona", personaId)
                .query((fila, numero) -> new PartidoAfectado(fila.getObject("id", UUID.class),
                        EstadoPartido.valueOf(fila.getString("estado")), fila.getObject("equipo_local_id", UUID.class),
                        fila.getString("local"), fila.getObject("equipo_visitante_id", UUID.class),
                        fila.getString("visitante"), fila.getObject("alineado_por", UUID.class),
                        fila.getInt("goles_local"), fila.getInt("goles_visitante")))
                .list();
    }

    /** Bloquea el partido antes de cambiar su resultado ({@code FOR UPDATE}). */
    void bloquear(UUID partidoId) {
        jdbc.sql("SELECT id FROM partidos WHERE id = :id FOR UPDATE").param("id", partidoId).query(UUID.class).single();
    }

    /** Marcador por default de la versión vigente de los parámetros de la temporada (DEC-24); vacío sin ellos. */
    Optional<MarcadorPorDefault> marcadorDefault(UUID temporadaId) {
        return jdbc.sql("""
                        SELECT p.goles_default_ganador, p.goles_default_perdedor
                          FROM siglim.parametros_vigentes(:temporada) p
                         WHERE p.id IS NOT NULL
                        """)
                .param("temporada", temporadaId)
                .query((fila, numero) -> new MarcadorPorDefault(fila.getInt("goles_default_ganador"),
                        fila.getInt("goles_default_perdedor")))
                .optional();
    }

    /**
     * Partido afectado por un efecto. En los retroactivos, {@code alineadoPor} es el equipo de la persona y los
     * goles son los del resultado vigente; en los pendientes, los tres son nulos.
     */
    record PartidoAfectado(UUID id, EstadoPartido estado, UUID localId, String local, UUID visitanteId,
                           String visitante, UUID alineadoPor, Integer golesLocal, Integer golesVisitante) {

        boolean esLocal(UUID equipoId) {
            return localId.equals(equipoId);
        }

        String nombre(UUID equipoId) {
            return esLocal(equipoId) ? local : visitante;
        }

        UUID rival(UUID equipoId) {
            return esLocal(equipoId) ? visitanteId : localId;
        }
    }

    record MarcadorPorDefault(int ganador, int perdedor) {
    }
}

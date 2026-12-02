package mx.tecnm.morelia.siglim.partidos;

import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

/**
 * Lectura de {@code v_estadisticas_jugador} (B-17.1, RF-054, DEC-272).
 *
 * <p>La vista calcula desde las cédulas {@code APROBADA} y tiene {@code security_invoker}: las políticas de
 * {@code registros_jugador} y {@code personas} ya ocultan los jugadores de otros clubes a una sesión de club.
 * Aun así el ámbito va en el {@code WHERE} y en el {@code COUNT} (ADR-0007): la liga ve todo; el club, los
 * jugadores alineados con sus equipos; el ámbito propio, solo a la persona de la sesión o a un menor bajo
 * su tutela.
 *
 * <p>Refs: B-17.1, RF-054, RNF-012, DEC-272, ADR-0007, ADR-0014
 */
@Repository
class EstadisticasJugadorRepository {

    private static final String DESDE = """
              FROM v_estadisticas_jugador v
              JOIN equipos e ON e.id = v.equipo_id
             WHERE v.grupo_id = :grupo AND v.liga_id = :liga
               AND (:todaLaLiga
                    OR e.club_id = ANY(:clubes)
                    OR (:propio AND siglim.es_titular(v.persona_id)))
            """;

    private final JdbcClient jdbc;

    EstadisticasJugadorRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Una página de jugadores: más goles primero, luego más partidos, y el nombre solo para presentar
     * los iguales <b>[PROPUESTA]</b> DEC-272.
     */
    List<EstadisticaJugadorDto> listar(UUID ligaId, UUID grupoId, AlcanceAutorizacion alcance, int pagina,
            int tamano) {
        return jdbc.sql("""
                        SELECT v.registro_jugador_id, v.persona_id, v.equipo_id, v.equipo,
                               concat_ws(' ', v.nombre, v.apellido_paterno, v.apellido_materno) AS jugador,
                               v.partidos, v.goles, v.autogoles, v.tarjetas_amarillas, v.tarjetas_rojas
                        """ + DESDE + """
                         ORDER BY v.goles DESC, v.partidos DESC, jugador, v.equipo, v.registro_jugador_id
                         LIMIT :limite OFFSET :desplazamiento
                        """)
                .param("grupo", grupoId)
                .param("liga", ligaId)
                .param("todaLaLiga", alcance.todaLaLiga())
                .param("clubes", new SqlArrayValue("uuid", alcance.clubes().toArray()))
                .param("propio", alcance.propio())
                .param("limite", tamano)
                .param("desplazamiento", (long) pagina * tamano)
                .query((fila, numero) -> new EstadisticaJugadorDto(
                        fila.getObject("registro_jugador_id", UUID.class),
                        fila.getObject("persona_id", UUID.class),
                        fila.getString("jugador"),
                        new ReferenciaDto(fila.getObject("equipo_id", UUID.class), fila.getString("equipo")),
                        fila.getInt("partidos"), fila.getInt("goles"), fila.getInt("autogoles"),
                        fila.getInt("tarjetas_amarillas"), fila.getInt("tarjetas_rojas")))
                .list();
    }

    long contar(UUID ligaId, UUID grupoId, AlcanceAutorizacion alcance) {
        return jdbc.sql("SELECT count(*) " + DESDE)
                .param("grupo", grupoId)
                .param("liga", ligaId)
                .param("todaLaLiga", alcance.todaLaLiga())
                .param("clubes", new SqlArrayValue("uuid", alcance.clubes().toArray()))
                .param("propio", alcance.propio())
                .query(Long.class)
                .single();
    }
}

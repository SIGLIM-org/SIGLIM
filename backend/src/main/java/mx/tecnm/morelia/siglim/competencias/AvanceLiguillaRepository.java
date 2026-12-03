package mx.tecnm.morelia.siglim.competencias;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.competencias.AvanceLlave.Marcador;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL del avance de la liguilla (B-25.2): el partido de llave, la fase y las llaves bloqueadas, el
 * resultado oficial vigente y las escrituras de {@code llaves.ganador_id}, los equipos de la llave
 * siguiente, {@code fases.campeon_id}, {@code fases.subcampeon_id} y {@code fases.estado}.
 *
 * <p><b>Candados.</b> Se bloquea primero la fase y después las llaves (la del partido y la siguiente), en ese
 * orden, con {@code FOR UPDATE}: dos aprobaciones de las semifinales que alimentan la misma final se
 * procesan una después de la otra, y el alta de un partido de llave (que bloquea la llave en
 * {@code programacion}) no se cruza con el avance.
 *
 * <p>Refs: B-25.2, RF-079, RF-080, RF-081, DEC-293, DEC-297, DEC-298, ADR-0014
 */
@Repository
class AvanceLiguillaRepository {

    private final JdbcClient jdbc;

    AvanceLiguillaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * El partido de la liga con su llave y la fase de esa llave. Vacío si el partido no es de la liga o no
     * tiene llave (fase regular).
     */
    Optional<PartidoDeLlave> partidoDeLlave(UUID ligaId, UUID partidoId) {
        return jdbc.sql("""
                        SELECT p.id, p.llave_id, l.fase_id, p.equipo_local_id, p.equipo_visitante_id
                          FROM partidos p
                          JOIN llaves l ON l.id = p.llave_id
                          JOIN fases f ON f.id = l.fase_id
                          JOIN grupos g ON g.id = f.grupo_id
                          JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                          JOIN temporadas t ON t.id = ct.temporada_id
                         WHERE p.id = :partido AND t.liga_id = :liga
                        """)
                .param("partido", partidoId)
                .param("liga", ligaId)
                .query((fila, numero) -> new PartidoDeLlave(fila.getObject("id", UUID.class),
                        fila.getObject("llave_id", UUID.class), fila.getObject("fase_id", UUID.class),
                        fila.getObject("equipo_local_id", UUID.class),
                        fila.getObject("equipo_visitante_id", UUID.class)))
                .optional();
    }

    /** La fase bloqueada hasta el fin de la transacción. */
    FaseBloqueada bloquearFase(UUID faseId) {
        return jdbc.sql("""
                        SELECT id, grupo_id, CAST(estado AS text) AS estado, campeon_id, subcampeon_id
                          FROM fases
                         WHERE id = :fase
                         FOR UPDATE
                        """)
                .param("fase", faseId)
                .query((fila, numero) -> new FaseBloqueada(fila.getObject("id", UUID.class),
                        fila.getObject("grupo_id", UUID.class), fila.getString("estado"),
                        fila.getObject("campeon_id", UUID.class), fila.getObject("subcampeon_id", UUID.class)))
                .single();
    }

    /** La llave bloqueada hasta el fin de la transacción. */
    LlaveBloqueada bloquearLlave(UUID llaveId) {
        return jdbc.sql("""
                        SELECT id, fase_id, ronda, orden, equipo_a_id, equipo_b_id, ganador_id, siguiente_llave_id
                          FROM llaves
                         WHERE id = :llave
                         FOR UPDATE
                        """)
                .param("llave", llaveId)
                .query((fila, numero) -> new LlaveBloqueada(fila.getObject("id", UUID.class),
                        fila.getObject("fase_id", UUID.class), fila.getInt("ronda"), fila.getInt("orden"),
                        fila.getObject("equipo_a_id", UUID.class), fila.getObject("equipo_b_id", UUID.class),
                        fila.getObject("ganador_id", UUID.class), fila.getObject("siguiente_llave_id", UUID.class)))
                .single();
    }

    /** Resultado oficial vigente del partido (RF-048, RF-052). */
    Optional<Marcador> resultadoVigente(UUID partidoId) {
        return jdbc.sql("""
                        SELECT goles_local, goles_visitante, penales_local, penales_visitante
                          FROM resultados
                         WHERE partido_id = :partido AND vigente
                        """)
                .param("partido", partidoId)
                .query((fila, numero) -> new Marcador(fila.getInt("goles_local"), fila.getInt("goles_visitante"),
                        fila.getObject("penales_local", Integer.class),
                        fila.getObject("penales_visitante", Integer.class)))
                .optional();
    }

    /** Siembra de cada equipo clasificado a la fase (DEC-293). */
    Map<UUID, Integer> siembras(UUID faseId) {
        Map<UUID, Integer> siembras = new HashMap<>();
        jdbc.sql("SELECT equipo_id, siembra FROM clasificados_fase WHERE fase_id = :fase")
                .param("fase", faseId)
                .query((fila, numero) -> Map.entry(fila.getObject("equipo_id", UUID.class), fila.getInt("siembra")))
                .list()
                .forEach(entrada -> siembras.put(entrada.getKey(), entrada.getValue()));
        return siembras;
    }

    /** {@code true} si la llave tiene un partido que no está {@code CANCELADO} (DEC-296). */
    boolean tienePartidoActivo(UUID llaveId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM partidos WHERE llave_id = :llave AND estado <> 'CANCELADO')")
                .param("llave", llaveId)
                .query(Boolean.class)
                .single();
    }

    /** Fija el equipo que avanza; {@code ck_llaves_ganador} exige que sea A o B. */
    void fijarGanador(UUID llaveId, UUID ganadorId) {
        jdbc.sql("UPDATE llaves SET ganador_id = :ganador WHERE id = :llave")
                .param("llave", llaveId)
                .param("ganador", ganadorId)
                .update();
    }

    /** Fija los equipos A y B de la llave; cualquiera puede ir nulo mientras falta el otro ganador. */
    void fijarEquipos(UUID llaveId, UUID equipoAId, UUID equipoBId) {
        jdbc.sql("""
                        UPDATE llaves
                           SET equipo_a_id = CAST(:equipoA AS uuid), equipo_b_id = CAST(:equipoB AS uuid)
                         WHERE id = :llave
                        """)
                .param("llave", llaveId)
                .param("equipoA", equipoAId)
                .param("equipoB", equipoBId)
                .update();
    }

    /** Registra campeón y subcampeón (RF-081) y deja la fase {@code CONCLUIDA}. */
    void concluir(UUID faseId, UUID campeonId, UUID subcampeonId) {
        jdbc.sql("""
                        UPDATE fases
                           SET campeon_id = :campeon, subcampeon_id = :subcampeon, estado = 'CONCLUIDA'
                         WHERE id = :fase
                        """)
                .param("fase", faseId)
                .param("campeon", campeonId)
                .param("subcampeon", subcampeonId)
                .update();
    }

    /** Partido de llave: su llave, la fase y los equipos local y visitante. */
    record PartidoDeLlave(UUID id, UUID llaveId, UUID faseId, UUID equipoLocalId, UUID equipoVisitanteId) {
    }

    /** Fila de {@code fases} bloqueada. */
    record FaseBloqueada(UUID id, UUID grupoId, String estado, UUID campeonId, UUID subcampeonId) {
    }

    /** Fila de {@code llaves} bloqueada. */
    record LlaveBloqueada(UUID id, UUID faseId, int ronda, int orden, UUID equipoAId, UUID equipoBId, UUID ganadorId,
                          UUID siguienteLlaveId) {
    }
}

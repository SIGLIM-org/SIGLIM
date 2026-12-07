package mx.tecnm.morelia.siglim.competencias;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ClasificadoDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ParametrosLiguillaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.PartidoLlaveDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.TemporadaDto;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Lecturas y escrituras de la liguilla de un grupo (M-10): la fase, su clasificación guardada en
 * {@code clasificados_fase} y sus llaves, más lo que se valida antes de generarla (temporada,
 * parámetros vigentes y partidos pendientes de la fase regular).
 *
 * <p>No escribe {@code llaves.ganador_id}, {@code fases.campeon_id} ni {@code partidos.llave_id}: el avance
 * y el campeón los escribe {@link AvanceLiguillaRepository} y la llave del partido, {@code programacion}
 * (B-25.2). Aquí solo se leen, con el partido de cada llave para la consulta (DEC-299). La tabla de
 * posiciones la da {@code partidos.TablaPosicionesService}.
 *
 * <p>Refs: B-25.1, B-25.2, RF-076, RF-077, RF-078, RF-080, DEC-291 a DEC-293, DEC-299, ADR-0014
 */
@Repository
class LiguillaRepository {

    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    private static final String GRUPO = """
            SELECT g.id AS grupo_id, g.nombre AS grupo_nombre,
                   t.id AS temporada_id, t.nombre AS temporada_nombre, CAST(t.estado AS text) AS temporada_estado,
                   c.id AS categoria_id, c.nombre AS categoria_nombre
              FROM grupos g
              JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
              JOIN categorias c ON c.id = ct.categoria_id
              JOIN temporadas t ON t.id = ct.temporada_id
             WHERE g.id = :grupo AND t.liga_id = :liga
            """;

    private static final String PARAMETROS = """
            SELECT p.id, p.version, p.es_demo, p.clasificados_liguilla,
                   CAST(p.formato_liguilla AS text) AS formato_liguilla, p.empate_liguilla_por_penales
            """;

    private final JdbcClient jdbc;

    LiguillaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Grupo de la liga con su temporada (y estado) y categoría, sin filtro de ámbito. */
    Optional<GrupoLiguilla> buscarGrupo(UUID ligaId, UUID grupoId) {
        return jdbc.sql(GRUPO)
                .param("grupo", grupoId)
                .param("liga", ligaId)
                .query(LiguillaRepository::aGrupo)
                .optional();
    }

    /**
     * Grupo de la liga bloqueado hasta el fin de la transacción: dos generaciones simultáneas se
     * hacen una después de la otra (la segunda ve la fase ya creada) y un sorteo del grupo, que bloquea
     * la misma fila, no cambia la tabla mientras se clasifica.
     */
    Optional<GrupoLiguilla> bloquearGrupo(UUID ligaId, UUID grupoId) {
        return jdbc.sql(GRUPO + " FOR UPDATE OF g")
                .param("grupo", grupoId)
                .param("liga", ligaId)
                .query(LiguillaRepository::aGrupo)
                .optional();
    }

    /** Versión vigente (la mayor) de los parámetros de la temporada, si tiene alguna. */
    Optional<ParametrosLiguilla> parametrosVigentes(UUID temporadaId) {
        return jdbc.sql(PARAMETROS + " FROM siglim.parametros_vigentes(:temporada) p WHERE p.id IS NOT NULL")
                .param("temporada", temporadaId)
                .query(LiguillaRepository::aParametros)
                .optional();
    }

    /** Una versión de parámetros por su id: la que usó la fase. */
    ParametrosLiguilla parametros(UUID parametrosId) {
        return jdbc.sql(PARAMETROS + " FROM parametros_temporada p WHERE p.id = :id")
                .param("id", parametrosId)
                .query(LiguillaRepository::aParametros)
                .single();
    }

    /**
     * Partidos de la fase regular del grupo (jornadas sin fase) que no están cancelados, y cuántos de
     * ellos siguen pendientes: todo lo que no está {@code FINALIZADO} con un resultado oficial vigente.
     */
    FaseRegular faseRegular(UUID grupoId) {
        return jdbc.sql("""
                        SELECT count(*) AS total,
                               count(*) FILTER (WHERE NOT (p.estado = 'FINALIZADO'
                                                           AND EXISTS (SELECT 1 FROM resultados r
                                                                        WHERE r.partido_id = p.id AND r.vigente)))
                                 AS pendientes
                          FROM partidos p
                          JOIN jornadas j ON j.id = p.jornada_id
                         WHERE j.grupo_id = :grupo AND j.fase_id IS NULL AND p.estado <> 'CANCELADO'
                        """)
                .param("grupo", grupoId)
                .query((fila, numero) -> new FaseRegular(fila.getInt("total"), fila.getInt("pendientes")))
                .single();
    }

    /** La liguilla del grupo, si ya se generó. */
    Optional<FaseGuardada> fase(UUID grupoId) {
        return jdbc.sql("""
                        SELECT f.id, CAST(f.estado AS text) AS estado, f.parametros_id, f.creado_en,
                               f.configurada_por, pf.nombre_mostrado AS configurada_por_nombre,
                               f.campeon_id, ec.nombre AS campeon_nombre,
                               f.subcampeon_id, es.nombre AS subcampeon_nombre
                          FROM fases f
                          LEFT JOIN perfiles pf ON pf.id = f.configurada_por
                          LEFT JOIN equipos ec ON ec.id = f.campeon_id
                          LEFT JOIN equipos es ON es.id = f.subcampeon_id
                         WHERE f.grupo_id = :grupo AND f.tipo = 'LIGUILLA'
                        """)
                .param("grupo", grupoId)
                .query((fila, numero) -> new FaseGuardada(fila.getObject("id", UUID.class), fila.getString("estado"),
                        fila.getObject("parametros_id", UUID.class),
                        referencia(fila, "configurada_por", "configurada_por_nombre"),
                        fila.getObject("creado_en", OffsetDateTime.class),
                        referencia(fila, "campeon_id", "campeon_nombre"),
                        referencia(fila, "subcampeon_id", "subcampeon_nombre")))
                .optional();
    }

    /** Clasificación guardada de la fase, en orden de siembra. */
    List<ClasificadoDto> clasificados(UUID faseId) {
        return jdbc.sql("""
                        SELECT cf.siembra, cf.posicion_tabla, cf.equipo_id, e.nombre AS equipo_nombre, cf.puntos
                          FROM clasificados_fase cf
                          JOIN equipos e ON e.id = cf.equipo_id
                         WHERE cf.fase_id = :fase
                         ORDER BY cf.siembra
                        """)
                .param("fase", faseId)
                .query((fila, numero) -> new ClasificadoDto(fila.getInt("siembra"), fila.getInt("posicion_tabla"),
                        referencia(fila, "equipo_id", "equipo_nombre"), fila.getInt("puntos")))
                .list();
    }

    /** Llaves de la fase por ronda y orden, con los nombres de sus equipos. */
    List<LlaveGuardada> llaves(UUID faseId) {
        return jdbc.sql("""
                        SELECT l.id, l.ronda, l.orden, l.siguiente_llave_id,
                               l.equipo_a_id, ea.nombre AS equipo_a_nombre,
                               l.equipo_b_id, eb.nombre AS equipo_b_nombre,
                               l.ganador_id, eg.nombre AS ganador_nombre
                          FROM llaves l
                          LEFT JOIN equipos ea ON ea.id = l.equipo_a_id
                          LEFT JOIN equipos eb ON eb.id = l.equipo_b_id
                          LEFT JOIN equipos eg ON eg.id = l.ganador_id
                         WHERE l.fase_id = :fase
                         ORDER BY l.ronda, l.orden
                        """)
                .param("fase", faseId)
                .query((fila, numero) -> new LlaveGuardada(fila.getObject("id", UUID.class), fila.getInt("ronda"),
                        fila.getInt("orden"), referencia(fila, "equipo_a_id", "equipo_a_nombre"),
                        referencia(fila, "equipo_b_id", "equipo_b_nombre"),
                        referencia(fila, "ganador_id", "ganador_nombre"),
                        fila.getObject("siguiente_llave_id", UUID.class)))
                .list();
    }

    /**
     * Partido no cancelado de cada llave de la fase, con su jornada, su cancha y su resultado oficial
     * vigente, en una sola consulta (DEC-299). Si una llave tuviera varios, gana el más reciente; el
     * índice {@code ux_partidos_llave_activo} solo admite uno.
     *
     * @return por id de llave; las llaves sin partido no aparecen
     */
    Map<UUID, PartidoLlaveDto> partidosDeLlaves(UUID faseId) {
        Map<UUID, PartidoLlaveDto> partidos = new HashMap<>();
        jdbc.sql("""
                        SELECT DISTINCT ON (p.llave_id)
                               p.llave_id, p.id, p.jornada_id, j.numero AS jornada_numero, p.inicio,
                               p.cancha_id, c.nombre AS cancha_nombre, CAST(p.estado AS text) AS estado,
                               r.id AS resultado_id, r.goles_local, r.goles_visitante,
                               r.penales_local, r.penales_visitante
                          FROM partidos p
                          JOIN llaves l ON l.id = p.llave_id
                          JOIN jornadas j ON j.id = p.jornada_id
                          JOIN canchas c ON c.id = p.cancha_id
                          LEFT JOIN resultados r ON r.partido_id = p.id AND r.vigente
                         WHERE l.fase_id = :fase AND p.estado <> 'CANCELADO'
                         ORDER BY p.llave_id, p.creado_en DESC, p.id DESC
                        """)
                .param("fase", faseId)
                .query((fila, numero) -> Map.entry(fila.getObject("llave_id", UUID.class), new PartidoLlaveDto(
                        fila.getObject("id", UUID.class),
                        fila.getObject("jornada_id", UUID.class),
                        fila.getInt("jornada_numero"),
                        aZona(fila.getObject("inicio", OffsetDateTime.class)),
                        referencia(fila, "cancha_id", "cancha_nombre"),
                        fila.getString("estado"),
                        fila.getObject("goles_local", Integer.class),
                        fila.getObject("goles_visitante", Integer.class),
                        fila.getObject("penales_local", Integer.class),
                        fila.getObject("penales_visitante", Integer.class),
                        fila.getObject("resultado_id", UUID.class) != null)))
                .list()
                .forEach(entrada -> partidos.put(entrada.getKey(), entrada.getValue()));
        return partidos;
    }

    /** Crea la liguilla del grupo ya en juego con la versión de parámetros usada (DEC-291). */
    UUID insertarFase(UUID grupoId, UUID parametrosId, UUID configuradaPor) {
        return jdbc.sql("""
                        INSERT INTO fases (grupo_id, tipo, parametros_id, estado, configurada_por)
                        VALUES (:grupo, 'LIGUILLA', :parametros, 'EN_JUEGO', :perfil)
                        RETURNING id
                        """)
                .param("grupo", grupoId)
                .param("parametros", parametrosId)
                .param("perfil", configuradaPor)
                .query(UUID.class)
                .single();
    }

    /** Guarda un equipo clasificado con su siembra (DEC-293). */
    void insertarClasificado(UUID faseId, UUID equipoId, int siembra, int posicionTabla, int puntos) {
        jdbc.sql("""
                        INSERT INTO clasificados_fase (fase_id, equipo_id, siembra, posicion_tabla, puntos)
                        VALUES (:fase, :equipo, :siembra, :posicion, :puntos)
                        """)
                .param("fase", faseId)
                .param("equipo", equipoId)
                .param("siembra", siembra)
                .param("posicion", posicionTabla)
                .param("puntos", puntos)
                .update();
    }

    /**
     * Crea una llave. Se insertan de la final hacia atrás para que {@code siguiente_llave_id} ya exista;
     * los equipos solo van en la ronda 1.
     */
    UUID insertarLlave(UUID faseId, int ronda, int orden, UUID equipoA, UUID equipoB, UUID siguienteLlaveId) {
        return jdbc.sql("""
                        INSERT INTO llaves (fase_id, ronda, orden, equipo_a_id, equipo_b_id, siguiente_llave_id)
                        VALUES (:fase, :ronda, :orden, :equipoA, :equipoB, :siguiente)
                        RETURNING id
                        """)
                .param("fase", faseId)
                .param("ronda", ronda)
                .param("orden", orden)
                .param("equipoA", equipoA)
                .param("equipoB", equipoB)
                .param("siguiente", siguienteLlaveId)
                .query(UUID.class)
                .single();
    }

    private static GrupoLiguilla aGrupo(ResultSet fila, int numero) throws SQLException {
        return new GrupoLiguilla(
                new ReferenciaDto(fila.getObject("grupo_id", UUID.class), fila.getString("grupo_nombre")),
                new TemporadaDto(fila.getObject("temporada_id", UUID.class), fila.getString("temporada_nombre"),
                        EstadoTemporada.valueOf(fila.getString("temporada_estado"))),
                new ReferenciaDto(fila.getObject("categoria_id", UUID.class), fila.getString("categoria_nombre")));
    }

    private static ParametrosLiguilla aParametros(ResultSet fila, int numero) throws SQLException {
        return new ParametrosLiguilla(fila.getObject("id", UUID.class), fila.getInt("version"),
                fila.getBoolean("es_demo"), fila.getInt("clasificados_liguilla"), fila.getString("formato_liguilla"),
                fila.getBoolean("empate_liguilla_por_penales"));
    }

    private static OffsetDateTime aZona(OffsetDateTime valor) {
        return valor == null ? null : valor.atZoneSameInstant(ZONA_DE_NEGOCIO).toOffsetDateTime();
    }

    private static ReferenciaDto referencia(ResultSet fila, String columnaId, String columnaNombre)
            throws SQLException {
        UUID id = fila.getObject(columnaId, UUID.class);
        return id == null ? null : new ReferenciaDto(id, fila.getString(columnaNombre));
    }

    /** Grupo con su temporada y categoría. */
    record GrupoLiguilla(ReferenciaDto grupo, TemporadaDto temporada, ReferenciaDto categoria) {
    }

    /** Valores de la liguilla en una versión de los parámetros de la temporada. */
    record ParametrosLiguilla(UUID id, int version, boolean esDemo, int clasificados, String formato,
                              boolean empatePorPenales) {

        ParametrosLiguillaDto dto() {
            return new ParametrosLiguillaDto(version, esDemo, clasificados, formato, empatePorPenales);
        }
    }

    /** Partidos no cancelados de la fase regular y cuántos siguen sin resultado oficial. */
    record FaseRegular(int total, int pendientes) {
    }

    /** Fila de {@code fases}. */
    record FaseGuardada(UUID id, String estado, UUID parametrosId, ReferenciaDto configuradaPor,
                        OffsetDateTime creadaEn, ReferenciaDto campeon, ReferenciaDto subcampeon) {
    }

    /** Fila de {@code llaves} con los nombres de sus equipos. */
    record LlaveGuardada(UUID id, int ronda, int orden, ReferenciaDto equipoA, ReferenciaDto equipoB,
                         ReferenciaDto ganador, UUID siguienteLlaveId) {
    }
}

package mx.tecnm.morelia.siglim.partidos;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import mx.tecnm.morelia.siglim.partidos.DefinicionDesempates.Enfrentamiento;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import mx.tecnm.morelia.siglim.temporadas.CriterioDesempate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

/**
 * Lecturas de la tabla de posiciones y escritura del sorteo de desempate (M-08.5).
 *
 * <p>La tabla se calcula con {@code calcular_tabla()} y nunca se guarda (RN-022). La visibilidad del
 * grupo usa el {@link AlcanceAutorizacion} de {@code partidos.partido:CONSULTAR}: la liga ve todos sus
 * grupos; el club, los grupos donde juega alguno de sus equipos; el ámbito propio, los grupos donde
 * la persona de la sesión (o un menor bajo su tutela) tiene un registro no rechazado
 * <b>[PROPUESTA]</b>, igual que el reporte de tabla (REP-003).
 *
 * <p>Refs: H-18.1, RF-049, RF-050, RF-053, RN-022, ADR-0007, ADR-0014
 */
@Repository
class TablaPosicionesRepository {

    private static final String GRUPO = """
            SELECT g.id AS grupo_id, g.nombre AS grupo_nombre,
                   t.id AS temporada_id, t.nombre AS temporada_nombre,
                   c.id AS categoria_id, c.nombre AS categoria_nombre
              FROM grupos g
              JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
              JOIN categorias c ON c.id = ct.categoria_id
              JOIN temporadas t ON t.id = ct.temporada_id
             WHERE g.id = :grupo AND t.liga_id = :liga
            """;

    private final JdbcClient jdbc;

    TablaPosicionesRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Grupo de la liga con su temporada y categoría, sin filtro de ámbito (foto de RF-051). */
    Optional<GrupoTabla> buscarEnLiga(UUID ligaId, UUID grupoId) {
        return jdbc.sql(GRUPO)
                .param("grupo", grupoId)
                .param("liga", ligaId)
                .query(TablaPosicionesRepository::aGrupo)
                .optional();
    }

    /** Grupo de la liga con su temporada y categoría, si es visible con ese alcance. */
    Optional<GrupoTabla> buscarVisible(UUID ligaId, UUID grupoId, AlcanceAutorizacion alcance) {
        return jdbc.sql(GRUPO + """
                           AND (:todaLaLiga
                                OR EXISTS (SELECT 1 FROM equipos e
                                            WHERE e.grupo_id = g.id AND e.club_id = ANY(:clubes))
                                OR (:propio AND EXISTS (SELECT 1 FROM equipos e
                                                          JOIN registros_jugador r ON r.equipo_id = e.id
                                                         WHERE e.grupo_id = g.id AND r.estado <> 'RECHAZADO'
                                                           AND siglim.es_titular(r.persona_id))))
                        """)
                .param("grupo", grupoId)
                .param("liga", ligaId)
                .param("todaLaLiga", alcance.todaLaLiga())
                .param("clubes", new SqlArrayValue("uuid", alcance.clubes().toArray()))
                .param("propio", alcance.propio())
                .query(TablaPosicionesRepository::aGrupo)
                .optional();
    }

    /**
     * Grupo de la liga bloqueado: dos sorteos simultáneos del mismo grupo se registran uno después
     * del otro y el segundo ve la tabla ya resuelta.
     */
    Optional<GrupoTabla> bloquear(UUID ligaId, UUID grupoId) {
        return jdbc.sql(GRUPO + " FOR UPDATE OF g")
                .param("grupo", grupoId)
                .param("liga", ligaId)
                .query(TablaPosicionesRepository::aGrupo)
                .optional();
    }

    /** Versión vigente de los parámetros de la temporada del grupo, si tiene alguna. */
    Optional<ParametrosVigentes> parametros(UUID grupoId) {
        return jdbc.sql("""
                        SELECT p.version, p.es_demo, p.puntos_victoria, p.puntos_empate, p.puntos_derrota,
                               CAST(p.criterios_desempate AS text[]) AS criterios
                          FROM siglim.parametros_vigentes(siglim.temporada_de_grupo(:grupo)) p
                         WHERE p.id IS NOT NULL
                        """)
                .param("grupo", grupoId)
                .query((fila, numero) -> new ParametrosVigentes(fila.getInt("version"), fila.getBoolean("es_demo"),
                        fila.getInt("puntos_victoria"), fila.getInt("puntos_empate"), fila.getInt("puntos_derrota"),
                        criterios(fila.getArray("criterios"))))
                .optional();
    }

    /** Filas de {@code calcular_tabla()} en su mismo orden (posición y nombre para presentar). */
    List<FilaCalculada> calcularTabla(UUID grupoId) {
        return jdbc.sql("""
                        SELECT posicion, equipo_id, equipo, pj, pg, pe, pp, gf, gc, dg, puntos, expulsiones
                          FROM siglim.calcular_tabla(:grupo)
                        """)
                .param("grupo", grupoId)
                .query((fila, numero) -> new FilaCalculada(fila.getInt("posicion"),
                        new ReferenciaDto(fila.getObject("equipo_id", UUID.class), fila.getString("equipo")),
                        fila.getInt("pj"), fila.getInt("pg"), fila.getInt("pe"), fila.getInt("pp"), fila.getInt("gf"),
                        fila.getInt("gc"), fila.getInt("dg"), fila.getInt("puntos"), fila.getInt("expulsiones")))
                .list();
    }

    /** Lugar de sorteo registrado por equipo del grupo (1 = mejor). */
    Map<UUID, Integer> sorteos(UUID grupoId) {
        return jdbc.sql("SELECT equipo_id, orden FROM sorteos_desempate WHERE grupo_id = :grupo")
                .param("grupo", grupoId)
                .query((fila, numero) -> Map.entry(fila.getObject("equipo_id", UUID.class), fila.getInt("orden")))
                .list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * Resultados oficiales vigentes de los partidos {@code FINALIZADO} de la fase regular del grupo: los
     * mismos que cuenta {@code calcular_tabla()} para el enfrentamiento directo.
     */
    List<Enfrentamiento> enfrentamientos(UUID grupoId) {
        return jdbc.sql("""
                        SELECT p.equipo_local_id, p.equipo_visitante_id, r.goles_local, r.goles_visitante
                          FROM partidos p
                          JOIN jornadas j ON j.id = p.jornada_id AND j.grupo_id = :grupo AND j.fase_id IS NULL
                          JOIN resultados r ON r.partido_id = p.id AND r.vigente
                         WHERE p.estado = 'FINALIZADO'
                        """)
                .param("grupo", grupoId)
                .query((fila, numero) -> new Enfrentamiento(fila.getObject("equipo_local_id", UUID.class),
                        fila.getObject("equipo_visitante_id", UUID.class), fila.getInt("goles_local"),
                        fila.getInt("goles_visitante")))
                .list();
    }

    /** Lugar más alto ya usado por un sorteo del grupo; {@code orden} es único por grupo. */
    int ultimoOrdenSorteo(UUID grupoId) {
        return jdbc.sql("SELECT coalesce(max(orden), 0) FROM sorteos_desempate WHERE grupo_id = :grupo")
                .param("grupo", grupoId)
                .query(Integer.class)
                .single();
    }

    /** Registra el lugar de sorteo de un equipo del grupo (DEC-27). */
    void insertarSorteo(UUID grupoId, UUID equipoId, int orden, UUID registradoPor) {
        jdbc.sql("""
                        INSERT INTO sorteos_desempate (grupo_id, equipo_id, orden, registrado_por)
                        VALUES (:grupo, :equipo, :orden, :perfil)
                        """)
                .param("grupo", grupoId)
                .param("equipo", equipoId)
                .param("orden", orden)
                .param("perfil", registradoPor)
                .update();
    }

    private static GrupoTabla aGrupo(ResultSet fila, int numero) throws SQLException {
        return new GrupoTabla(
                new ReferenciaDto(fila.getObject("grupo_id", UUID.class), fila.getString("grupo_nombre")),
                new ReferenciaDto(fila.getObject("temporada_id", UUID.class), fila.getString("temporada_nombre")),
                new ReferenciaDto(fila.getObject("categoria_id", UUID.class), fila.getString("categoria_nombre")));
    }

    private static List<CriterioDesempate> criterios(Array arreglo) throws SQLException {
        return Arrays.stream((String[]) arreglo.getArray()).map(CriterioDesempate::valueOf).toList();
    }

    /** Grupo con su temporada y categoría. */
    record GrupoTabla(ReferenciaDto grupo, ReferenciaDto temporada, ReferenciaDto categoria) {
    }

    /** Valores de la versión vigente de los parámetros que usa la tabla. */
    record ParametrosVigentes(int version, boolean esDemo, int puntosVictoria, int puntosEmpate, int puntosDerrota,
                              List<CriterioDesempate> criterios) {
    }

    /** Fila tal como la devuelve {@code calcular_tabla()}. */
    record FilaCalculada(int posicion, ReferenciaDto equipo, int pj, int pg, int pe, int pp, int gf, int gc, int dg,
                         int puntos, int expulsiones) {
    }
}

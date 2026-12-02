package mx.tecnm.morelia.siglim.portal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import mx.tecnm.morelia.siglim.temporadas.TipoCategoria;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL del portal público. Solo lee {@code v_publica_estructura}, {@code v_publica_programacion},
 * {@code v_publica_resultados} y {@code calcular_tabla()}, nunca tablas base: la transacción corre
 * como {@code siglim_publico}, que no puede leer otra cosa (ADR-0014), y las vistas ya dejan fuera lo
 * no publicado (VAL-014) y los datos personales (RNF-012). Todos los valores van como parámetros.
 *
 * <p>El orden por categoría sale de {@code v_publica_estructura} (una fila por grupo), con
 * {@code LEFT JOIN} para no perder un partido publicado si su temporada no aparece en la estructura.
 * Los instantes se devuelven en la zona de la liga (convenciones de API §1).
 *
 * <p>Refs: H-19.1, RF-082, RF-083, RF-084, RF-089, VAL-014, RNF-012, DEC-247 a DEC-250, ADR-0014
 */
@Repository
class PortalRepository {

    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    private static final String COLUMNAS_ESTRUCTURA = """
            SELECT temporada_id, temporada, temporada_estado, fecha_inicio, fecha_fin, parametros_demo,
                   categoria_id, categoria, categoria_tipo, categoria_orden, grupo_id, grupo
              FROM v_publica_estructura
            """;

    private final JdbcClient jdbc;

    PortalRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ── Estructura (DEC-247) ────────────────────────────────────────────────────────────────

    /**
     * Filas de la temporada publicada vigente de la liga: la {@code ACTIVA} o, si no hay, la
     * {@code CERRADA} con la fecha de inicio más reciente. Vacío si no hay ninguna. Ordenadas por
     * orden de categoría y nombre de grupo.
     */
    List<FilaEstructura> estructuraVigente(UUID ligaId) {
        return jdbc.sql(COLUMNAS_ESTRUCTURA + """
                         WHERE liga_id = :ligaId
                           AND temporada_id = (SELECT temporada_id FROM v_publica_estructura
                                                WHERE liga_id = :ligaId
                                                ORDER BY temporada_estado = 'ACTIVA' DESC, fecha_inicio DESC,
                                                         temporada_id
                                                LIMIT 1)
                         ORDER BY categoria_orden NULLS LAST, categoria, grupo
                        """)
                .param("ligaId", ligaId)
                .query(PortalRepository::filaEstructura)
                .list();
    }

    /** El grupo con su temporada y categoría, si pertenece a una temporada publicada de la liga. */
    Optional<FilaEstructura> grupoPublicado(UUID ligaId, UUID grupoId) {
        return jdbc.sql(COLUMNAS_ESTRUCTURA + " WHERE liga_id = :ligaId AND grupo_id = :grupoId")
                .param("ligaId", ligaId)
                .param("grupoId", grupoId)
                .query(PortalRepository::filaEstructura)
                .optional();
    }

    // ── Programación (DEC-248) ──────────────────────────────────────────────────────────────

    /** Partidos publicados del rango, sin los {@code CANCELADO}; por inicio, categoría, grupo y cancha. */
    List<PartidoPublicoDto> programacion(UUID ligaId, ConsultaPortal consulta) {
        StringBuilder sql = new StringBuilder("""
                SELECT p.partido_id, p.inicio, p.estado, p.categoria_id, p.categoria, p.grupo_id, p.grupo,
                       p.jornada, p.es_fase_final, p.equipo_local_id, p.equipo_local,
                       p.equipo_visitante_id, p.equipo_visitante, p.cancha, p.sede
                  FROM v_publica_programacion p
                  LEFT JOIN v_publica_estructura e ON e.grupo_id = p.grupo_id
                 WHERE p.liga_id = :ligaId
                   AND p.estado <> 'CANCELADO'
                   AND p.inicio >= :desde AND p.inicio < :hasta
                """);
        filtros(sql, "p", consulta);
        sql.append(" ORDER BY p.inicio, e.categoria_orden NULLS LAST, p.grupo, p.cancha, p.partido_id");

        return parametros(jdbc.sql(sql.toString()), ligaId, consulta)
                .query((fila, numero) -> new PartidoPublicoDto(
                        fila.getObject("partido_id", UUID.class),
                        enZona(fila.getObject("inicio", OffsetDateTime.class)),
                        EstadoPartido.valueOf(fila.getString("estado")),
                        referencia(fila, "categoria_id", "categoria"),
                        referencia(fila, "grupo_id", "grupo"),
                        jornada(fila),
                        referencia(fila, "equipo_local_id", "equipo_local"),
                        referencia(fila, "equipo_visitante_id", "equipo_visitante"),
                        new CanchaPublicaDto(fila.getString("cancha")),
                        fila.getString("sede")))
                .list();
    }

    // ── Resultados (DEC-249) ────────────────────────────────────────────────────────────────

    /** Resultados oficiales vigentes del rango, del partido más reciente al más antiguo. */
    List<ResultadoPublicoDto> resultados(UUID ligaId, ConsultaPortal consulta) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.partido_id, r.inicio, r.categoria_id, r.categoria, r.grupo_id, r.grupo,
                       r.jornada, r.es_fase_final, r.equipo_local_id, r.equipo_local,
                       r.equipo_visitante_id, r.equipo_visitante, r.goles_local, r.goles_visitante,
                       r.penales_local, r.penales_visitante, r.por_default, r.version_resultado,
                       r.oficial_desde
                  FROM v_publica_resultados r
                  LEFT JOIN v_publica_estructura e ON e.grupo_id = r.grupo_id
                 WHERE r.liga_id = :ligaId
                   AND r.inicio >= :desde AND r.inicio < :hasta
                """);
        filtros(sql, "r", consulta);
        sql.append(" ORDER BY r.inicio DESC, e.categoria_orden NULLS LAST, r.grupo, r.partido_id");

        return parametros(jdbc.sql(sql.toString()), ligaId, consulta)
                .query((fila, numero) -> {
                    int version = fila.getInt("version_resultado");
                    return new ResultadoPublicoDto(
                            fila.getObject("partido_id", UUID.class),
                            enZona(fila.getObject("inicio", OffsetDateTime.class)),
                            referencia(fila, "categoria_id", "categoria"),
                            referencia(fila, "grupo_id", "grupo"),
                            jornada(fila),
                            referencia(fila, "equipo_local_id", "equipo_local"),
                            referencia(fila, "equipo_visitante_id", "equipo_visitante"),
                            new MarcadorPublicoDto(fila.getInt("goles_local"), fila.getInt("goles_visitante"),
                                    fila.getObject("penales_local", Integer.class),
                                    fila.getObject("penales_visitante", Integer.class),
                                    fila.getBoolean("por_default")),
                            version,
                            version > 1,
                            enZona(fila.getObject("oficial_desde", OffsetDateTime.class)));
                })
                .list();
    }

    // ── Tabla (DEC-250) ─────────────────────────────────────────────────────────────────────

    /**
     * Filas de {@code calcular_tabla()} en su mismo orden (posición y nombre del equipo), sin
     * expulsiones. La tabla se calcula, no se guarda (RN-022).
     */
    List<FilaTablaPublicaDto> tabla(UUID grupoId) {
        return jdbc.sql("""
                        SELECT posicion, equipo_id, equipo, pj, pg, pe, pp, gf, gc, dg, puntos
                          FROM calcular_tabla(:grupoId)
                         ORDER BY posicion, equipo
                        """)
                .param("grupoId", grupoId)
                .query((fila, numero) -> new FilaTablaPublicaDto(fila.getInt("posicion"),
                        referencia(fila, "equipo_id", "equipo"), fila.getInt("pj"), fila.getInt("pg"),
                        fila.getInt("pe"), fila.getInt("pp"), fila.getInt("gf"), fila.getInt("gc"),
                        fila.getInt("dg"), fila.getInt("puntos")))
                .list();
    }

    // ── Estadísticas de jugador (B-17.1, DEC-273) ────────────────────────────────────────────

    /**
     * Jugadores del grupo con consentimiento de difusión ({@code v_publica_estadisticas_jugador}, RF-145): más
     * goles primero, luego más partidos y el nombre solo para presentar los iguales.
     */
    List<EstadisticaJugadorPublicaDto> estadisticasJugador(UUID ligaId, UUID grupoId) {
        return jdbc.sql("""
                        SELECT jugador, equipo_id, equipo, partidos, goles, autogoles, tarjetas_amarillas,
                               tarjetas_rojas
                          FROM v_publica_estadisticas_jugador
                         WHERE liga_id = :ligaId AND grupo_id = :grupoId
                         ORDER BY goles DESC, partidos DESC, jugador, equipo
                        """)
                .param("ligaId", ligaId)
                .param("grupoId", grupoId)
                .query((fila, numero) -> new EstadisticaJugadorPublicaDto(fila.getString("jugador"),
                        referencia(fila, "equipo_id", "equipo"), fila.getInt("partidos"), fila.getInt("goles"),
                        fila.getInt("autogoles"), fila.getInt("tarjetas_amarillas"), fila.getInt("tarjetas_rojas")))
                .list();
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────

    /** Agrega solo las condiciones de los filtros presentes; los valores van como parámetros. */
    private static void filtros(StringBuilder sql, String alias, ConsultaPortal consulta) {
        if (consulta.categoriaId() != null) {
            sql.append(" AND ").append(alias).append(".categoria_id = :categoriaId");
        }
        if (consulta.grupoId() != null) {
            sql.append(" AND ").append(alias).append(".grupo_id = :grupoId");
        }
        if (consulta.equipoId() != null) {
            sql.append(" AND (").append(alias).append(".equipo_local_id = :equipoId OR ")
                    .append(alias).append(".equipo_visitante_id = :equipoId)");
        }
    }

    private static JdbcClient.StatementSpec parametros(JdbcClient.StatementSpec sentencia, UUID ligaId,
            ConsultaPortal consulta) {
        sentencia.param("ligaId", ligaId)
                .param("desde", consulta.desde())
                .param("hasta", consulta.hasta());
        if (consulta.categoriaId() != null) {
            sentencia.param("categoriaId", consulta.categoriaId());
        }
        if (consulta.grupoId() != null) {
            sentencia.param("grupoId", consulta.grupoId());
        }
        if (consulta.equipoId() != null) {
            sentencia.param("equipoId", consulta.equipoId());
        }
        return sentencia;
    }

    private static FilaEstructura filaEstructura(ResultSet fila, int numero) throws SQLException {
        String estado = fila.getString("temporada_estado");
        String tipo = fila.getString("categoria_tipo");
        return new FilaEstructura(
                fila.getObject("temporada_id", UUID.class),
                fila.getString("temporada"),
                EstadoTemporada.valueOf(estado),
                fila.getObject("fecha_inicio", LocalDate.class),
                fila.getObject("fecha_fin", LocalDate.class),
                fila.getBoolean("parametros_demo"),
                fila.getObject("categoria_id", UUID.class),
                fila.getString("categoria"),
                tipo == null ? null : TipoCategoria.valueOf(tipo),
                fila.getObject("categoria_orden", Integer.class),
                fila.getObject("grupo_id", UUID.class),
                fila.getString("grupo"));
    }

    private static ReferenciaPublicaDto referencia(ResultSet fila, String columnaId, String columnaNombre)
            throws SQLException {
        return new ReferenciaPublicaDto(fila.getObject(columnaId, UUID.class), fila.getString(columnaNombre));
    }

    private static JornadaPublicaDto jornada(ResultSet fila) throws SQLException {
        return new JornadaPublicaDto(fila.getInt("jornada"), fila.getBoolean("es_fase_final"));
    }

    private static OffsetDateTime enZona(OffsetDateTime instante) {
        return instante == null ? null : instante.atZoneSameInstant(ZONA_DE_NEGOCIO).toOffsetDateTime();
    }
}

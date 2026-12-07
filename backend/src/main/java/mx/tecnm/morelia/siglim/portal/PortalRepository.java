package mx.tecnm.morelia.siglim.portal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.disciplina.SujetoSancion;
import mx.tecnm.morelia.siglim.disciplina.TipoSancion;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import mx.tecnm.morelia.siglim.temporadas.TipoCategoria;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL del portal público. Solo lee las vistas {@code v_publica_*} (estructura, programación, resultados,
 * jornadas, descansos, comunicados, sanciones, equipos y estadísticas de jugador) y
 * {@code calcular_tabla()}, nunca tablas base: la transacción corre
 * como {@code siglim_publico}, que no puede leer otra cosa (ADR-0014), y las vistas ya dejan fuera lo
 * no publicado (VAL-014) y los datos personales (RNF-012). Todos los valores van como parámetros.
 *
 * <p>El orden por categoría sale de {@code v_publica_estructura} (una fila por grupo), con
 * {@code LEFT JOIN} para no perder un partido publicado si su temporada no aparece en la estructura.
 * Los instantes se devuelven en la zona de la liga (convenciones de API §1).
 *
 * <p>Refs: H-19.1, B-26.1, DEF-16, RF-082 a RF-089, VAL-014, RNF-012, DEC-247 a DEC-250, DEC-276 a DEC-279,
 * ADR-0014
 */
@Repository
class PortalRepository {

    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    private static final String COLUMNAS_ESTRUCTURA = """
            SELECT temporada_id, temporada, temporada_estado, fecha_inicio, fecha_fin, parametros_demo,
                   categoria_id, categoria, categoria_tipo, categoria_orden, grupo_id, grupo
              FROM v_publica_estructura
            """;

    /**
     * Temporada publicada vigente de la liga {@code :ligaId}: la {@code ACTIVA} o, si no hay, la {@code CERRADA}
     * con la fecha de inicio más reciente (DEC-247). La misma que muestra el encabezado del portal.
     */
    private static final String TEMPORADA_VIGENTE = """
            (SELECT temporada_id FROM v_publica_estructura
              WHERE liga_id = :ligaId
              ORDER BY temporada_estado = 'ACTIVA' DESC, fecha_inicio DESC, temporada_id
              LIMIT 1)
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
                           AND temporada_id = """ + TEMPORADA_VIGENTE + """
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

    /**
     * Partidos publicados del rango, sin los {@code CANCELADO}; por inicio, categoría, grupo y cancha. Sin
     * {@code grupoId} ni {@code equipoId}, solo los de la temporada vigente ({@link #TEMPORADA_VIGENTE}): un
     * partido que quedó {@code EN_CURSO} en una temporada ya cerrada no aparece bajo la temporada activa, aunque
     * se filtre por su categoría, que es de la liga y no de la temporada (DEF-16). El grupo y el equipo ya son
     * de una sola temporada, como en los equipos (DEC-279).
     */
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
        if (consulta.grupoId() == null && consulta.equipoId() == null) {
            sql.append(" AND p.temporada_id = ").append(TEMPORADA_VIGENTE);
        }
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

    // ── Calendario (B-26.1, DEC-276) ─────────────────────────────────────────────────────────

    /**
     * Jornadas publicadas del grupo ({@code v_publica_jornadas}) sin partidos: primero la fase regular y
     * luego las de fase final, cada una por número.
     */
    List<JornadaCalendarioDto> jornadasPublicadas(UUID ligaId, UUID grupoId) {
        return jdbc.sql("""
                        SELECT jornada_id, numero, es_fase_final, fecha_inicio, fecha_fin
                          FROM v_publica_jornadas
                         WHERE liga_id = :ligaId AND grupo_id = :grupoId
                         ORDER BY es_fase_final, numero, fecha_inicio NULLS LAST, jornada_id
                        """)
                .param("ligaId", ligaId)
                .param("grupoId", grupoId)
                .query((fila, numero) -> new JornadaCalendarioDto(fila.getObject("jornada_id", UUID.class),
                        fila.getInt("numero"), fila.getBoolean("es_fase_final"),
                        fila.getObject("fecha_inicio", LocalDate.class), fila.getObject("fecha_fin", LocalDate.class),
                        List.of()))
                .list();
    }

    /**
     * Partidos de las jornadas publicadas del grupo ({@code v_publica_programacion}), sin los
     * {@code CANCELADO} como en la programación (DEC-248), con su resultado oficial vigente si lo tienen
     * ({@code v_publica_resultados}). Por inicio, cancha e identificador.
     */
    List<FilaCalendario> partidosCalendario(UUID ligaId, UUID grupoId) {
        return jdbc.sql("""
                        SELECT p.jornada_id, p.partido_id, p.inicio, p.estado, p.cancha, p.sede,
                               p.equipo_local_id, p.equipo_local, p.equipo_visitante_id, p.equipo_visitante,
                               r.partido_id AS con_resultado, r.goles_local, r.goles_visitante, r.penales_local,
                               r.penales_visitante, r.por_default
                          FROM v_publica_programacion p
                          LEFT JOIN v_publica_resultados r ON r.partido_id = p.partido_id
                         WHERE p.liga_id = :ligaId AND p.grupo_id = :grupoId
                           AND p.estado <> 'CANCELADO'
                         ORDER BY p.inicio, p.cancha, p.partido_id
                        """)
                .param("ligaId", ligaId)
                .param("grupoId", grupoId)
                .query((fila, numero) -> {
                    ResultadoCalendarioDto resultado = fila.getObject("con_resultado", UUID.class) == null ? null
                            : new ResultadoCalendarioDto(fila.getInt("goles_local"), fila.getInt("goles_visitante"),
                                    fila.getObject("penales_local", Integer.class),
                                    fila.getObject("penales_visitante", Integer.class), fila.getBoolean("por_default"));
                    String cancha = fila.getString("cancha");
                    return new FilaCalendario(fila.getObject("jornada_id", UUID.class), new PartidoCalendarioDto(
                            fila.getObject("partido_id", UUID.class),
                            false,
                            enZona(fila.getObject("inicio", OffsetDateTime.class)),
                            cancha == null ? null : new CanchaPublicaDto(cancha),
                            fila.getString("sede"),
                            referencia(fila, "equipo_local_id", "equipo_local"),
                            referencia(fila, "equipo_visitante_id", "equipo_visitante"),
                            EstadoPartido.valueOf(fila.getString("estado")),
                            resultado));
                })
                .list();
    }

    /** Descansos de las jornadas publicadas del grupo ({@code v_publica_descansos}, RF-037), por equipo. */
    List<FilaCalendario> descansos(UUID ligaId, UUID grupoId) {
        return jdbc.sql("""
                        SELECT jornada_id, emparejamiento_id, equipo_id, equipo
                          FROM v_publica_descansos
                         WHERE liga_id = :ligaId AND grupo_id = :grupoId
                         ORDER BY equipo, emparejamiento_id
                        """)
                .param("ligaId", ligaId)
                .param("grupoId", grupoId)
                .query((fila, numero) -> new FilaCalendario(fila.getObject("jornada_id", UUID.class),
                        new PartidoCalendarioDto(fila.getObject("emparejamiento_id", UUID.class), true, null, null, null,
                                referencia(fila, "equipo_id", "equipo"), null, null, null)))
                .list();
    }

    // ── Comunicados (B-26.1, DEC-277) ────────────────────────────────────────────────────────

    /** Comunicados publicados de la liga, del más reciente al más antiguo, con el cuerpo completo. */
    List<ComunicadoPublicoDto> comunicados(UUID ligaId, long desplazamiento, int tamano) {
        return jdbc.sql("""
                        SELECT comunicado_id, titulo, cuerpo, publicado_en
                          FROM v_publica_comunicados
                         WHERE liga_id = :ligaId
                         ORDER BY publicado_en DESC NULLS LAST, comunicado_id
                         LIMIT :tamano OFFSET :desplazamiento
                        """)
                .param("ligaId", ligaId)
                .param("tamano", tamano)
                .param("desplazamiento", desplazamiento)
                .query(PortalRepository::comunicado)
                .list();
    }

    /** Total de comunicados publicados de la liga, para la envoltura de paginación. */
    long contarComunicados(UUID ligaId) {
        return jdbc.sql("SELECT count(*) FROM v_publica_comunicados WHERE liga_id = :ligaId")
                .param("ligaId", ligaId)
                .query(Long.class)
                .single();
    }

    /** El comunicado, si está publicado y es de la liga. */
    Optional<ComunicadoPublicoDto> comunicado(UUID ligaId, UUID comunicadoId) {
        return jdbc.sql("""
                        SELECT comunicado_id, titulo, cuerpo, publicado_en
                          FROM v_publica_comunicados
                         WHERE liga_id = :ligaId AND comunicado_id = :id
                        """)
                .param("ligaId", ligaId)
                .param("id", comunicadoId)
                .query(PortalRepository::comunicado)
                .optional();
    }

    // ── Sanciones (B-26.1, DEC-278) ──────────────────────────────────────────────────────────

    /**
     * Sanciones vigentes y publicadas ({@code v_publica_sanciones}), de la más reciente a la más antigua
     * por {@code vigente_desde}. {@code categoriaId} es la categoría del catálogo y {@code equipoId} el
     * equipo sancionado o el del registro del jugador. La vista no expone CURP, folio ni monto.
     */
    List<SancionPublicaDto> sanciones(UUID ligaId, UUID categoriaId, UUID equipoId) {
        StringBuilder sql = new StringBuilder("""
                SELECT sancion_id, tipo, sujeto, sancionado, equipo_id, equipo, categoria_id, categoria,
                       partidos, partidos_cumplidos, vigente_desde, vigente_hasta, articulo, articulo_descripcion
                  FROM v_publica_sanciones
                 WHERE liga_id = :ligaId
                """);
        if (categoriaId != null) {
            sql.append(" AND categoria_id = :categoriaId");
        }
        if (equipoId != null) {
            sql.append(" AND equipo_id = :equipoId");
        }
        sql.append(" ORDER BY vigente_desde DESC, publicada_en DESC, sancion_id");
        JdbcClient.StatementSpec sentencia = jdbc.sql(sql.toString()).param("ligaId", ligaId);
        if (categoriaId != null) {
            sentencia.param("categoriaId", categoriaId);
        }
        if (equipoId != null) {
            sentencia.param("equipoId", equipoId);
        }
        return sentencia.query((fila, numero) -> {
            Integer partidos = fila.getObject("partidos", Integer.class);
            String articulo = fila.getString("articulo");
            return new SancionPublicaDto(
                    fila.getObject("sancion_id", UUID.class),
                    TipoSancion.valueOf(fila.getString("tipo")),
                    SujetoSancion.valueOf(fila.getString("sujeto")),
                    fila.getString("sancionado"),
                    referenciaOpcional(fila, "equipo_id", "equipo"),
                    referenciaOpcional(fila, "categoria_id", "categoria"),
                    partidos,
                    partidos == null ? null : fila.getInt("partidos_cumplidos"),
                    fila.getObject("vigente_desde", LocalDate.class),
                    fila.getObject("vigente_hasta", LocalDate.class),
                    articulo == null ? null : new ArticuloPublicoDto(articulo, fila.getString("articulo_descripcion")));
        }).list();
    }

    // ── Equipos (B-26.1, DEC-279) ────────────────────────────────────────────────────────────

    /**
     * Equipos activos de una temporada publicada ({@code v_publica_equipos}), por orden de categoría,
     * nombre del equipo y grupo. Con {@code grupoId}, los de ese grupo; sin él, los de la temporada
     * vigente (la misma de {@link #estructuraVigente}), con {@code categoriaId} opcional.
     */
    List<EquipoPublicoDto> equipos(UUID ligaId, UUID categoriaId, UUID grupoId) {
        StringBuilder sql = new StringBuilder("""
                SELECT q.equipo_id, q.equipo, q.club_id, q.club, q.categoria_id, q.categoria, q.grupo_id, q.grupo
                  FROM v_publica_equipos q
                  LEFT JOIN v_publica_estructura e ON e.grupo_id = q.grupo_id
                 WHERE q.liga_id = :ligaId
                   AND q.estado <> 'BAJA'
                """);
        if (grupoId != null) {
            sql.append(" AND q.grupo_id = :grupoId");
        } else {
            sql.append(" AND q.temporada_id = ").append(TEMPORADA_VIGENTE);
        }
        if (categoriaId != null) {
            sql.append(" AND q.categoria_id = :categoriaId");
        }
        sql.append(" ORDER BY e.categoria_orden NULLS LAST, q.categoria, q.equipo, q.grupo, q.equipo_id");
        JdbcClient.StatementSpec sentencia = jdbc.sql(sql.toString()).param("ligaId", ligaId);
        if (grupoId != null) {
            sentencia.param("grupoId", grupoId);
        }
        if (categoriaId != null) {
            sentencia.param("categoriaId", categoriaId);
        }
        return sentencia.query((fila, numero) -> new EquipoPublicoDto(
                fila.getObject("equipo_id", UUID.class),
                fila.getString("equipo"),
                referencia(fila, "club_id", "club"),
                referencia(fila, "categoria_id", "categoria"),
                referenciaOpcional(fila, "grupo_id", "grupo"))).list();
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────

    private static ComunicadoPublicoDto comunicado(ResultSet fila, int numero) throws SQLException {
        return new ComunicadoPublicoDto(fila.getObject("comunicado_id", UUID.class), fila.getString("titulo"),
                fila.getString("cuerpo"), enZona(fila.getObject("publicado_en", OffsetDateTime.class)));
    }

    /** La referencia, o {@code null} si la columna del identificador viene vacía. */
    private static ReferenciaPublicaDto referenciaOpcional(ResultSet fila, String columnaId, String columnaNombre)
            throws SQLException {
        UUID id = fila.getObject(columnaId, UUID.class);
        return id == null ? null : new ReferenciaPublicaDto(id, fila.getString(columnaNombre));
    }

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

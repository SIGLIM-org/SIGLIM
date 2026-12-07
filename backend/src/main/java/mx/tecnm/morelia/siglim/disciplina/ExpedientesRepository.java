package mx.tecnm.morelia.siglim.disciplina;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.ArticuloCitadoDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.FolioDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.IncidenciaDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.IncidenciaResumenDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.InvolucradoDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.PartidoDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.ResolucionDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.TipoIncidenciaDto;
import mx.tecnm.morelia.siglim.disciplina.SancionDto.ContextoDto;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

/**
 * SQL de la revisión y resolución de expedientes y de la consulta de sanciones (H-27.2).
 *
 * <ul>
 *   <li><b>Partes del expediente.</b> Los clubes y personas a los que pertenece: los involucrados de la
 *       incidencia (con el club del equipo involucrado y el del equipo en que se alineó la persona
 *       involucrada) y los sujetos de sus sanciones (con el club del registro del jugador sancionado en la
 *       temporada del expediente). Con ellas se arma el objetivo del detalle y el filtro
 *       del listado (ADR-0007); RLS ({@code expediente_visible}) es la última garantía.</li>
 *   <li><b>Listados.</b> Una consulta por página y la misma condición en el {@code COUNT}; los involucrados
 *       de la página salen en una segunda consulta, sin N+1.</li>
 *   <li><b>Nombres.</b> El de una persona sale de {@code personas} con RLS: si la sesión no la ve, el
 *       nombre es {@code null} (RNF-012). Nunca CURP ni datos de contacto.</li>
 *   <li><b>Contexto de la sanción (B-20.1, DEC-278).</b> Equipo, club y categoría del sujeto con un
 *       {@code LEFT JOIN LATERAL} que repite la regla de {@code v_publica_sanciones}: el registro del jugador
 *       en la temporada de la sanción, el vigente primero y luego el más reciente.</li>
 * </ul>
 *
 * <p>Refs: H-27.2, B-20.1, RF-066, RF-068, RF-057, RF-058, RF-062, RF-063, RF-064, RF-065, ADR-0007
 */
@Repository
class ExpedientesRepository {

    /** Partes del expediente {@code x}: {@code (club_id, persona_id)}, con nulos donde no aplica. */
    private static final String PARTES = """
            SELECT siglim.club_de_equipo(v.equipo_id) AS club_id, v.persona_id
              FROM incidencia_involucrados v WHERE v.incidencia_id = x.incidencia_id
            UNION ALL
            SELECT siglim.club_de_equipo(a.equipo_id), NULL
              FROM incidencia_involucrados v
              JOIN incidencias i ON i.id = v.incidencia_id
              JOIN alineaciones a ON a.cedula_id = i.cedula_id
              JOIN registros_jugador r ON r.id = a.registro_jugador_id AND r.persona_id = v.persona_id
             WHERE v.incidencia_id = x.incidencia_id
            UNION ALL
            SELECT coalesce(s.club_id, siglim.club_de_equipo(s.equipo_id)), s.persona_id
              FROM resoluciones rs JOIN sanciones s ON s.resolucion_id = rs.id
             WHERE rs.expediente_id = x.id
            UNION ALL
            SELECT e.club_id, NULL
              FROM resoluciones rs
              JOIN sanciones s ON s.resolucion_id = rs.id
              JOIN registros_jugador r ON r.persona_id = s.persona_id AND r.temporada_id = s.temporada_id
              JOIN equipos e ON e.id = r.equipo_id
             WHERE rs.expediente_id = x.id
            """;

    private static final String DESDE_EXPEDIENTE = """
              FROM expedientes x
              JOIN temporadas tm ON tm.id = x.temporada_id
              LEFT JOIN incidencias i ON i.id = x.incidencia_id
              LEFT JOIN tipos_incidencia ti ON ti.id = i.tipo_incidencia_id
              LEFT JOIN cedulas c ON c.id = i.cedula_id
              LEFT JOIN partidos p ON p.id = c.partido_id
              LEFT JOIN equipos el ON el.id = p.equipo_local_id
              LEFT JOIN equipos ev ON ev.id = p.equipo_visitante_id
            """;

    private static final String COLUMNAS_EXPEDIENTE = """
            SELECT x.id, x.folio, x.origen, x.estado, x.descripcion, x.abierto_en,
                   tm.id AS temporada_id, tm.nombre AS temporada_nombre,
                   i.id AS incidencia_id, i.minuto, i.descripcion AS incidencia_descripcion, c.id AS cedula_id,
                   ti.id AS tipo_id, ti.codigo AS tipo_codigo, ti.nombre AS tipo_nombre,
                   p.id AS partido_id, p.inicio, el.id AS local_id, el.nombre AS local_nombre,
                   ev.id AS visitante_id, ev.nombre AS visitante_nombre
            """;

    private static final String VISIBLE_EXPEDIENTE = """
             x.liga_id = :liga
             AND (:todaLaLiga OR EXISTS (SELECT 1 FROM (""" + PARTES + """
                  ) pa WHERE pa.club_id = ANY(:clubes)
                          OR (:propio AND pa.persona_id IS NOT NULL AND siglim.es_titular(pa.persona_id))))
             AND (CAST(:estadoFiltro AS text) IS NULL OR x.estado = CAST(:estadoFiltro AS siglim.estado_expediente))
             AND (CAST(:temporadaFiltro AS uuid) IS NULL OR x.temporada_id = CAST(:temporadaFiltro AS uuid))
            """;

    private static final String NOMBRE_PERSONA =
            "concat_ws(' ', pe.nombre, pe.apellido_paterno, pe.apellido_materno)";

    private static final String DESDE_SANCION = """
              FROM sanciones s
              JOIN resoluciones rs ON rs.id = s.resolucion_id
              JOIN expedientes x ON x.id = rs.expediente_id
              LEFT JOIN articulos ar ON ar.id = rs.articulo_id
              LEFT JOIN personas pe ON pe.id = s.persona_id
              LEFT JOIN equipos eq ON eq.id = s.equipo_id
              LEFT JOIN clubes cl ON cl.id = s.club_id
              LEFT JOIN LATERAL (
                SELECT rj.equipo_id
                  FROM registros_jugador rj
                 WHERE s.sujeto = 'JUGADOR' AND rj.persona_id = s.persona_id AND rj.temporada_id = s.temporada_id
                 ORDER BY rj.estado IN ('PENDIENTE_VALIDACION', 'ACTIVO', 'SUSPENDIDO') DESC, rj.alta_en DESC,
                          rj.creado_en DESC
                 LIMIT 1) reg ON true
              LEFT JOIN equipos ceq ON ceq.id = coalesce(s.equipo_id, reg.equipo_id)
              LEFT JOIN clubes ccl ON ccl.id = coalesce(s.club_id, ceq.club_id)
              LEFT JOIN grupos cgr ON cgr.id = ceq.grupo_id
              LEFT JOIN categorias_temporada cct ON cct.id = cgr.categoria_temporada_id
              LEFT JOIN categorias cca ON cca.id = cct.categoria_id
            """;

    private static final String COLUMNAS_SANCION = """
            SELECT s.id, s.resolucion_id, s.tipo, s.sujeto, s.efecto, s.persona_id,
                   """ + NOMBRE_PERSONA + """
             AS persona_nombre, pe.id AS persona_visible,
                   s.equipo_id, eq.nombre AS equipo_nombre, s.club_id, cl.nombre AS club_nombre,
                   s.partidos, s.partidos_cumplidos, s.puntos, s.monto, s.vigente_desde, s.vigente_hasta, s.estado,
                   x.id AS expediente_id, x.folio, ar.id AS articulo_id, ar.numero AS articulo_numero,
                   ar.descripcion AS articulo_descripcion, s.publicada_en,
                   ceq.id AS contexto_equipo_id, ceq.nombre AS contexto_equipo_nombre,
                   ccl.id AS contexto_club_id, ccl.nombre AS contexto_club_nombre,
                   cca.id AS contexto_categoria_id, cca.nombre AS contexto_categoria_nombre
            """;

    private static final String VISIBLE_SANCION = """
             x.liga_id = :liga
             AND (:todaLaLiga
                  OR coalesce(s.club_id, siglim.club_de_equipo(s.equipo_id)) = ANY(:clubes)
                  OR (s.persona_id IS NOT NULL AND EXISTS (
                        SELECT 1 FROM registros_jugador r JOIN equipos e ON e.id = r.equipo_id
                         WHERE r.persona_id = s.persona_id AND r.temporada_id = s.temporada_id
                           AND e.club_id = ANY(:clubes)))
                  OR (:propio AND s.persona_id IS NOT NULL AND siglim.es_titular(s.persona_id)))
             AND (CAST(:vigente AS boolean) IS NULL OR (s.estado = 'VIGENTE') = CAST(:vigente AS boolean))
             AND (CAST(:sujetoFiltro AS text) IS NULL OR s.sujeto = CAST(:sujetoFiltro AS siglim.sujeto_sancion))
             AND (CAST(:temporadaFiltro AS uuid) IS NULL OR s.temporada_id = CAST(:temporadaFiltro AS uuid))
             AND (CAST(:publicada AS boolean) IS NULL OR (s.publicada_en IS NOT NULL) = CAST(:publicada AS boolean))
             AND (CAST(:categoriaFiltro AS uuid) IS NULL OR cca.id = CAST(:categoriaFiltro AS uuid))
             AND (CAST(:clubFiltro AS uuid) IS NULL OR ccl.id = CAST(:clubFiltro AS uuid))
            """;

    private final JdbcClient jdbc;

    ExpedientesRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ── Expedientes ─────────────────────────────────────────────────────────────────────────────

    /** Página de expedientes visibles: los más antiguos primero (cola de trabajo de F-30), luego el folio. */
    List<ExpedienteResumenDto> listar(UUID ligaId, FiltroExpedientes filtro, AlcanceAutorizacion alcance) {
        List<FilaExpediente> filas = conFiltrosExpediente(jdbc.sql(COLUMNAS_EXPEDIENTE + DESDE_EXPEDIENTE
                        + " WHERE " + VISIBLE_EXPEDIENTE
                        + " ORDER BY x.abierto_en, x.folio LIMIT :limite OFFSET :desplazamiento"),
                ligaId, filtro, alcance)
                .param("limite", filtro.tamano())
                .param("desplazamiento", (long) filtro.pagina() * filtro.tamano())
                .query(ExpedientesRepository::aFila)
                .list();
        Map<UUID, List<InvolucradoDto>> involucrados = involucradosDe(filas.stream().map(FilaExpediente::id).toList());
        return filas.stream()
                .map(fila -> new ExpedienteResumenDto(fila.id(), fila.folio(), fila.origen(), fila.estado(),
                        fila.abiertoEn(), fila.temporada(),
                        fila.incidencia() == null ? null
                                : new IncidenciaResumenDto(fila.incidencia().tipo(), fila.incidencia().minuto()),
                        fila.partido(), involucrados.getOrDefault(fila.id(), List.of())))
                .toList();
    }

    /** Total del listado con la misma condición que la página. */
    long contar(UUID ligaId, FiltroExpedientes filtro, AlcanceAutorizacion alcance) {
        return conFiltrosExpediente(jdbc.sql("SELECT count(*) FROM expedientes x WHERE " + VISIBLE_EXPEDIENTE),
                ligaId, filtro, alcance)
                .query(Long.class)
                .single();
    }

    private static StatementSpec conFiltrosExpediente(StatementSpec sentencia, UUID ligaId, FiltroExpedientes filtro,
            AlcanceAutorizacion alcance) {
        return conAlcance(sentencia, ligaId, alcance)
                .param("estadoFiltro", filtro.estado() == null ? null : filtro.estado().name(), Types.VARCHAR)
                .param("temporadaFiltro", filtro.temporadaId(), Types.OTHER);
    }

    /** El expediente de la liga, sin filtrar por ámbito (lo decide el servicio con las partes). */
    Optional<FilaExpediente> buscar(UUID ligaId, UUID id) {
        return jdbc.sql(COLUMNAS_EXPEDIENTE + DESDE_EXPEDIENTE + " WHERE x.id = :id AND x.liga_id = :liga")
                .param("id", id)
                .param("liga", ligaId)
                .query(ExpedientesRepository::aFila)
                .optional();
    }

    /** Clubes y personas del expediente, para el objetivo de la autorización (ADR-0007). */
    Partes partes(UUID id) {
        List<Partes> filas = jdbc.sql("SELECT pa.club_id, pa.persona_id FROM expedientes x, LATERAL (" + PARTES
                        + ") pa WHERE x.id = :id")
                .param("id", id)
                .query((fila, numero) -> new Partes(
                        fila.getObject("club_id", UUID.class) == null ? Set.of()
                                : Set.of(fila.getObject("club_id", UUID.class)),
                        fila.getObject("persona_id", UUID.class) == null ? Set.of()
                                : Set.of(fila.getObject("persona_id", UUID.class))))
                .list();
        List<UUID> clubes = new ArrayList<>();
        List<UUID> personas = new ArrayList<>();
        filas.forEach(parte -> {
            clubes.addAll(parte.clubes());
            personas.addAll(parte.personas());
        });
        return new Partes(Set.copyOf(clubes), Set.copyOf(personas));
    }

    /** Lee el expediente y toma su candado: serializa la revisión y la resolución hasta el fin de la transacción. */
    Optional<ExpedienteBloqueado> bloquear(UUID ligaId, UUID id) {
        return jdbc.sql("""
                        SELECT id, folio, origen, estado, incidencia_id, temporada_id
                          FROM expedientes WHERE id = :id AND liga_id = :liga FOR UPDATE
                        """)
                .param("id", id)
                .param("liga", ligaId)
                .query((fila, numero) -> new ExpedienteBloqueado(
                        fila.getObject("id", UUID.class),
                        fila.getString("folio"),
                        OrigenExpediente.valueOf(fila.getString("origen")),
                        EstadoExpediente.valueOf(fila.getString("estado")),
                        fila.getObject("incidencia_id", UUID.class),
                        fila.getObject("temporada_id", UUID.class)))
                .optional();
    }

    /** Involucrados de los expedientes, en el orden de captura de la incidencia (equipos y luego personas). */
    Map<UUID, List<InvolucradoDto>> involucradosDe(Collection<UUID> expedientes) {
        Map<UUID, List<InvolucradoDto>> resultado = new LinkedHashMap<>();
        if (expedientes.isEmpty()) {
            return resultado;
        }
        jdbc.sql("""
                        SELECT x.id AS expediente_id, v.persona_id, v.equipo_id,
                               coalesce(eq.nombre, CASE WHEN pe.id IS NOT NULL THEN\s""" + NOMBRE_PERSONA + """
                         END) AS nombre
                          FROM expedientes x
                          JOIN incidencia_involucrados v ON v.incidencia_id = x.incidencia_id
                          LEFT JOIN equipos eq ON eq.id = v.equipo_id
                          LEFT JOIN personas pe ON pe.id = v.persona_id
                         WHERE x.id = ANY(:ids)
                         ORDER BY x.id, v.persona_id NULLS FIRST, eq.nombre, v.id
                        """)
                .param("ids", new SqlArrayValue("uuid", expedientes.toArray()))
                .query((fila, numero) -> {
                    resultado.computeIfAbsent(fila.getObject("expediente_id", UUID.class), clave -> new ArrayList<>())
                            .add(new InvolucradoDto(fila.getObject("persona_id", UUID.class),
                                    fila.getObject("equipo_id", UUID.class), fila.getString("nombre")));
                    return null;
                })
                .list();
        return resultado;
    }

    /** Personas y equipos involucrados en la incidencia, y los clubes de esos equipos (RF-058). */
    Involucrados involucradosDeIncidencia(UUID incidenciaId) {
        List<UUID[]> filas = jdbc.sql("""
                        SELECT v.persona_id, v.equipo_id, siglim.club_de_equipo(v.equipo_id) AS club_id
                          FROM incidencia_involucrados v WHERE v.incidencia_id = :incidencia
                        """)
                .param("incidencia", incidenciaId)
                .query((fila, numero) -> new UUID[] {fila.getObject("persona_id", UUID.class),
                        fila.getObject("equipo_id", UUID.class), fila.getObject("club_id", UUID.class)})
                .list();
        List<UUID> personas = new ArrayList<>();
        List<UUID> equipos = new ArrayList<>();
        List<UUID> clubes = new ArrayList<>();
        for (UUID[] fila : filas) {
            if (fila[0] != null) {
                personas.add(fila[0]);
            }
            if (fila[1] != null) {
                equipos.add(fila[1]);
                clubes.add(fila[2]);
            }
        }
        return new Involucrados(Set.copyOf(personas), Set.copyOf(equipos), Set.copyOf(clubes));
    }

    /** Temporada de la liga con el año de su inicio, para el folio. */
    Optional<TemporadaFolio> buscarTemporada(UUID ligaId, UUID temporadaId) {
        return jdbc.sql("""
                        SELECT id, CAST(extract(year FROM fecha_inicio) AS integer) AS anio
                          FROM temporadas WHERE id = :id AND liga_id = :liga
                        """)
                .param("id", temporadaId)
                .param("liga", ligaId)
                .query(TemporadaFolio.class)
                .optional();
    }

    boolean existePersona(UUID personaId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM personas WHERE id = :id)")
                .param("id", personaId).query(Boolean.class).single();
    }

    boolean existeEquipo(UUID ligaId, UUID equipoId) {
        return jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM equipos e JOIN clubes c ON c.id = e.club_id
                                        WHERE e.id = :id AND c.liga_id = :liga)
                        """)
                .param("id", equipoId).param("liga", ligaId).query(Boolean.class).single();
    }

    boolean existeClub(UUID ligaId, UUID clubId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM clubes WHERE id = :id AND liga_id = :liga)")
                .param("id", clubId).param("liga", ligaId).query(Boolean.class).single();
    }

    /** Expediente manual {@code ABIERTO}; el trigger escribe su historial. */
    UUID insertarManual(UUID ligaId, UUID temporadaId, String folio, String descripcion, UUID perfilId) {
        return jdbc.sql("""
                        INSERT INTO expedientes (liga_id, temporada_id, folio, origen, estado, descripcion, abierto_por)
                        VALUES (:liga, :temporada, :folio, 'MANUAL', 'ABIERTO', :descripcion, :perfil)
                        RETURNING id
                        """)
                .param("liga", ligaId)
                .param("temporada", temporadaId)
                .param("folio", folio)
                .param("descripcion", descripcion)
                .param("perfil", perfilId)
                .query(UUID.class)
                .single();
    }

    /** Cambia el estado; el trigger valida la transición (RF-062) y escribe el historial con el motivo. */
    void cambiarEstado(UUID id, EstadoExpediente estado) {
        jdbc.sql("""
                        UPDATE expedientes SET estado = CAST(:estado AS siglim.estado_expediente), actualizado_en = now()
                         WHERE id = :id
                        """)
                .param("estado", estado.name())
                .param("id", id)
                .update();
    }

    // ── Resoluciones y sanciones ────────────────────────────────────────────────────────────────

    /** Resolución de primera instancia; inmutable por {@code tg_resoluciones_inmutable} (RF-065). */
    UUID insertarResolucion(UUID expedienteId, UUID articuloId, String fundamentos, boolean sinSancion,
            UUID perfilId) {
        return jdbc.sql("""
                        INSERT INTO resoluciones (expediente_id, instancia, articulo_id, fundamentos, sin_sancion,
                                                  resuelta_por)
                        VALUES (:expediente, 'PRIMERA', :articulo, :fundamentos, :sinSancion, :perfil)
                        RETURNING id
                        """)
                .param("expediente", expedienteId)
                .param("articulo", articuloId)
                .param("fundamentos", fundamentos)
                .param("sinSancion", sinSancion)
                .param("perfil", perfilId)
                .query(UUID.class)
                .single();
    }

    /** Sanción {@code VIGENTE} con su vigencia calculada (RF-063). */
    UUID insertarSancion(UUID resolucionId, UUID temporadaId, SancionNueva sancion) {
        return jdbc.sql("""
                        INSERT INTO sanciones (resolucion_id, tipo, sujeto, efecto, persona_id, equipo_id, club_id,
                                               temporada_id, partidos, puntos, monto, vigente_desde, vigente_hasta)
                        VALUES (:resolucion, CAST(:tipo AS siglim.tipo_sancion), CAST(:sujeto AS siglim.sujeto_sancion),
                                CAST(:efecto AS siglim.efecto_sancion), :persona, :equipo, :club, :temporada,
                                :partidos, :puntos, :monto, :desde, :hasta)
                        RETURNING id
                        """)
                .param("resolucion", resolucionId)
                .param("tipo", sancion.tipo().name())
                .param("sujeto", sancion.sujeto().name())
                .param("efecto", sancion.efecto().name())
                .param("persona", sancion.personaId())
                .param("equipo", sancion.equipoId())
                .param("club", sancion.clubId())
                .param("temporada", temporadaId)
                .param("partidos", sancion.partidos(), Types.SMALLINT)
                .param("puntos", sancion.puntos(), Types.SMALLINT)
                .param("monto", sancion.monto(), Types.NUMERIC)
                .param("desde", sancion.vigenteDesde())
                .param("hasta", sancion.vigenteHasta(), Types.DATE)
                .query(UUID.class)
                .single();
    }

    /** Resoluciones del expediente con sus sanciones, de la más antigua a la más reciente. */
    List<ResolucionDto> resoluciones(UUID expedienteId) {
        List<ResolucionDto> resoluciones = jdbc.sql("""
                        SELECT rs.id, rs.instancia, rs.fundamentos, rs.sin_sancion, rs.resuelta_en,
                               ar.id AS articulo_id, ar.numero AS articulo_numero, ar.descripcion AS articulo_descripcion
                          FROM resoluciones rs LEFT JOIN articulos ar ON ar.id = rs.articulo_id
                         WHERE rs.expediente_id = :expediente
                         ORDER BY rs.resuelta_en, rs.id
                        """)
                .param("expediente", expedienteId)
                .query((fila, numero) -> new ResolucionDto(fila.getObject("id", UUID.class), fila.getString("instancia"),
                        articulo(fila), fila.getString("fundamentos"), fila.getBoolean("sin_sancion"),
                        fila.getObject("resuelta_en", OffsetDateTime.class), new ArrayList<>()))
                .list();
        if (resoluciones.isEmpty()) {
            return resoluciones;
        }
        Map<UUID, ResolucionDto> porId = new LinkedHashMap<>();
        resoluciones.forEach(resolucion -> porId.put(resolucion.id(), resolucion));
        jdbc.sql(COLUMNAS_SANCION + DESDE_SANCION + " WHERE x.id = :expediente ORDER BY s.creado_en, s.id")
                .param("expediente", expedienteId)
                .query((fila, numero) -> {
                    porId.get(fila.getObject("resolucion_id", UUID.class)).sanciones().add(aSancion(fila));
                    return null;
                })
                .list();
        return resoluciones.stream()
                .map(r -> new ResolucionDto(r.id(), r.instancia(), r.articulo(), r.fundamentos(), r.sinSancion(),
                        r.resueltaEn(), List.copyOf(r.sanciones())))
                .toList();
    }

    /** Página de sanciones visibles: las más recientes primero. */
    List<SancionDto> listarSanciones(UUID ligaId, FiltroSanciones filtro, AlcanceAutorizacion alcance) {
        return conFiltrosSancion(jdbc.sql(COLUMNAS_SANCION + DESDE_SANCION + " WHERE " + VISIBLE_SANCION
                        + " ORDER BY s.vigente_desde DESC, s.creado_en DESC, s.id LIMIT :limite OFFSET :desplazamiento"),
                ligaId, filtro, alcance)
                .param("limite", filtro.tamano())
                .param("desplazamiento", (long) filtro.pagina() * filtro.tamano())
                .query((fila, numero) -> aSancion(fila))
                .list();
    }

    long contarSanciones(UUID ligaId, FiltroSanciones filtro, AlcanceAutorizacion alcance) {
        return conFiltrosSancion(jdbc.sql("SELECT count(*) " + DESDE_SANCION + " WHERE " + VISIBLE_SANCION),
                ligaId, filtro, alcance)
                .query(Long.class)
                .single();
    }

    private static StatementSpec conFiltrosSancion(StatementSpec sentencia, UUID ligaId, FiltroSanciones filtro,
            AlcanceAutorizacion alcance) {
        return conAlcance(sentencia, ligaId, alcance)
                .param("vigente", filtro.vigente(), Types.BOOLEAN)
                .param("sujetoFiltro", filtro.sujeto() == null ? null : filtro.sujeto().name(), Types.VARCHAR)
                .param("temporadaFiltro", filtro.temporadaId(), Types.OTHER)
                .param("publicada", filtro.publicada(), Types.BOOLEAN)
                .param("categoriaFiltro", filtro.categoriaId(), Types.OTHER)
                .param("clubFiltro", filtro.clubId(), Types.OTHER);
    }

    /** La sanción de la liga con su contexto, sin filtrar por ámbito (para responder después de publicarla). */
    Optional<SancionDto> buscarSancion(UUID ligaId, UUID id) {
        return jdbc.sql(COLUMNAS_SANCION + DESDE_SANCION + " WHERE s.id = :id AND x.liga_id = :liga")
                .param("id", id)
                .param("liga", ligaId)
                .query((fila, numero) -> aSancion(fila))
                .optional();
    }

    /**
     * Lee la sanción de la liga (por la de su expediente) y toma su candado: serializa dos publicaciones
     * simultáneas hasta el fin de la transacción.
     */
    Optional<SancionBloqueada> bloquearSancion(UUID ligaId, UUID id) {
        return jdbc.sql("""
                        SELECT s.id, x.folio, s.tipo, s.sujeto, s.estado, s.temporada_id, s.publicada_en
                          FROM sanciones s
                          JOIN resoluciones rs ON rs.id = s.resolucion_id
                          JOIN expedientes x ON x.id = rs.expediente_id
                         WHERE s.id = :id AND x.liga_id = :liga
                           FOR UPDATE OF s
                        """)
                .param("id", id)
                .param("liga", ligaId)
                .query((fila, numero) -> new SancionBloqueada(
                        fila.getObject("id", UUID.class),
                        fila.getString("folio"),
                        TipoSancion.valueOf(fila.getString("tipo")),
                        SujetoSancion.valueOf(fila.getString("sujeto")),
                        EstadoSancion.valueOf(fila.getString("estado")),
                        fila.getObject("temporada_id", UUID.class),
                        fila.getObject("publicada_en", OffsetDateTime.class)))
                .optional();
    }

    /** Autoriza la difusión: {@code publicable} y {@code publicada_en} en un solo paso (RF-068, ck_sanciones_publicacion). */
    void publicarSancion(UUID id) {
        jdbc.sql("UPDATE sanciones SET publicable = true, publicada_en = now() WHERE id = :id")
                .param("id", id)
                .update();
    }

    private static StatementSpec conAlcance(StatementSpec sentencia, UUID ligaId, AlcanceAutorizacion alcance) {
        return sentencia
                .param("liga", ligaId)
                .param("todaLaLiga", alcance.todaLaLiga())
                .param("propio", alcance.propio())
                .param("clubes", new SqlArrayValue("uuid", alcance.clubes().toArray()));
    }

    // ── Mapeo ───────────────────────────────────────────────────────────────────────────────────

    private static FilaExpediente aFila(ResultSet fila, int numero) throws SQLException {
        UUID incidenciaId = fila.getObject("incidencia_id", UUID.class);
        IncidenciaDto incidencia = incidenciaId == null ? null : new IncidenciaDto(incidenciaId,
                fila.getObject("cedula_id", UUID.class),
                new TipoIncidenciaDto(fila.getLong("tipo_id"), fila.getString("tipo_codigo"), fila.getString("tipo_nombre")),
                (Integer) fila.getObject("minuto", Integer.class), fila.getString("incidencia_descripcion"));
        UUID partidoId = fila.getObject("partido_id", UUID.class);
        PartidoDto partido = partidoId == null ? null : new PartidoDto(partidoId,
                fila.getObject("inicio", OffsetDateTime.class),
                new ReferenciaDto(fila.getObject("local_id", UUID.class), fila.getString("local_nombre")),
                new ReferenciaDto(fila.getObject("visitante_id", UUID.class), fila.getString("visitante_nombre")));
        return new FilaExpediente(fila.getObject("id", UUID.class), fila.getString("folio"),
                OrigenExpediente.valueOf(fila.getString("origen")), EstadoExpediente.valueOf(fila.getString("estado")),
                fila.getString("descripcion"), fila.getObject("abierto_en", OffsetDateTime.class),
                new ReferenciaDto(fila.getObject("temporada_id", UUID.class), fila.getString("temporada_nombre")),
                incidencia, partido);
    }

    private static SancionDto aSancion(ResultSet fila) throws SQLException {
        UUID personaId = fila.getObject("persona_id", UUID.class);
        UUID equipoId = fila.getObject("equipo_id", UUID.class);
        UUID clubId = fila.getObject("club_id", UUID.class);
        boolean personaVisible = fila.getObject("persona_visible", UUID.class) != null;
        return new SancionDto(fila.getObject("id", UUID.class),
                TipoSancion.valueOf(fila.getString("tipo")),
                SujetoSancion.valueOf(fila.getString("sujeto")),
                EfectoSancion.valueOf(fila.getString("efecto")),
                personaId == null ? null
                        : new ReferenciaDto(personaId, personaVisible ? fila.getString("persona_nombre") : null),
                equipoId == null ? null : new ReferenciaDto(equipoId, fila.getString("equipo_nombre")),
                clubId == null ? null : new ReferenciaDto(clubId, fila.getString("club_nombre")),
                fila.getObject("partidos", Integer.class),
                fila.getInt("partidos_cumplidos"),
                fila.getObject("puntos", Integer.class),
                fila.getObject("monto", BigDecimal.class),
                fila.getObject("vigente_desde", LocalDate.class),
                fila.getObject("vigente_hasta", LocalDate.class),
                EstadoSancion.valueOf(fila.getString("estado")),
                new FolioDto(fila.getObject("expediente_id", UUID.class), fila.getString("folio")),
                articulo(fila),
                fila.getObject("publicada_en", OffsetDateTime.class),
                new ContextoDto(referencia(fila, "contexto_equipo"), referencia(fila, "contexto_club"),
                        referencia(fila, "contexto_categoria")),
                List.of());
    }

    private static ReferenciaDto referencia(ResultSet fila, String prefijo) throws SQLException {
        UUID id = fila.getObject(prefijo + "_id", UUID.class);
        return id == null ? null : new ReferenciaDto(id, fila.getString(prefijo + "_nombre"));
    }

    private static ArticuloCitadoDto articulo(ResultSet fila) throws SQLException {
        UUID id = fila.getObject("articulo_id", UUID.class);
        return id == null ? null
                : new ArticuloCitadoDto(id, fila.getString("articulo_numero"), fila.getString("articulo_descripcion"));
    }

    // ── Tipos internos ──────────────────────────────────────────────────────────────────────────

    /** Expediente con su incidencia y partido de origen, sin involucrados ni resoluciones. */
    record FilaExpediente(UUID id, String folio, OrigenExpediente origen, EstadoExpediente estado, String descripcion,
                          OffsetDateTime abiertoEn, ReferenciaDto temporada, IncidenciaDto incidencia,
                          PartidoDto partido) {
    }

    /** Expediente bloqueado para revisarlo o resolverlo. */
    record ExpedienteBloqueado(UUID id, String folio, OrigenExpediente origen, EstadoExpediente estado,
                               UUID incidenciaId, UUID temporadaId) {
    }

    /** Sanción bloqueada para publicarla, con el folio de su expediente. */
    record SancionBloqueada(UUID id, String folio, TipoSancion tipo, SujetoSancion sujeto, EstadoSancion estado,
                            UUID temporadaId, OffsetDateTime publicadaEn) {
    }

    /** Clubes y personas a los que pertenece el expediente. */
    record Partes(Set<UUID> clubes, Set<UUID> personas) {
    }

    /** Involucrados de una incidencia y los clubes de sus equipos. */
    record Involucrados(Set<UUID> personas, Set<UUID> equipos, Set<UUID> clubesDeEquipos) {
    }

    /** Temporada con el año de su inicio. */
    record TemporadaFolio(UUID id, int anio) {
    }

    /** Sanción validada, lista para guardarse. */
    record SancionNueva(TipoSancion tipo, SujetoSancion sujeto, EfectoSancion efecto, UUID personaId, UUID equipoId,
                        UUID clubId, Integer partidos, Integer puntos, BigDecimal monto, LocalDate vigenteDesde,
                        LocalDate vigenteHasta) {
    }
}

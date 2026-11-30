package mx.tecnm.morelia.siglim.reportes;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

/**
 * Consultas de solo lectura de los reportes REP-001 a REP-014 (B-28.1, RF-091).
 *
 * <ul>
 *   <li><b>Ámbito en el SQL (ADR-0007).</b> Cada consulta lleva {@code (:todaLaLiga OR <club> =
 *       ANY(:clubes))} en el {@code WHERE} y el total usa la misma consulta: una fila fuera del ámbito
 *       no aparece ni se cuenta. El club es el de los equipos del partido, el del equipo o el registro
 *       del jugador, el del cobro, el del árbitro o el de la afiliación, según el reporte (DEC-244).</li>
 *   <li><b>Filtros.</b> Todos los del reporte se envían siempre como parámetros; un {@code NULL} no
 *       filtra. Nunca se concatena un valor del usuario.</li>
 *   <li><b>Datos personales (RNF-012, DEC-244).</b> Ningún reporte selecciona CURP, fecha de
 *       nacimiento, correo ni teléfono; los nombres de personas salen de {@code personas} con su RLS
 *       ({@code LEFT JOIN}: si la persona no es visible, el nombre va vacío).</li>
 *   <li><b>Orden estable.</b> Cada consulta termina con un desempate por {@code id}.</li>
 * </ul>
 *
 * <p>Refs: B-28.1, RF-091, RNF-012, RNF-016, DEC-243, DEC-244, ADR-0007
 */
@Repository
class ReporteRepository {

    private static final ZoneId ZONA = ZoneId.of("America/Mexico_City");
    private static final String DIA = " AT TIME ZONE 'America/Mexico_City')::date";

    /** Uniones del partido con su jornada, grupo, categoría, temporada, equipos y cancha. */
    private static final String PARTIDO = """
             FROM partidos p
             JOIN jornadas j ON j.id = p.jornada_id
             JOIN grupos g ON g.id = j.grupo_id
             JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
             JOIN categorias c ON c.id = ct.categoria_id
             JOIN temporadas t ON t.id = ct.temporada_id
             JOIN equipos l ON l.id = p.equipo_local_id
             JOIN equipos v ON v.id = p.equipo_visitante_id
             JOIN canchas k ON k.id = p.cancha_id
            WHERE t.liga_id = :ligaId
              AND (:todaLaLiga OR l.club_id = ANY(:clubes) OR v.club_id = ANY(:clubes))
            """;

    /** Registro más reciente de la persona en la temporada de la sanción, con su equipo y categoría. */
    private static final String REGISTRO_DE_LA_SANCION = """
             LEFT JOIN LATERAL (
                   SELECT e.nombre AS equipo, e.club_id, cl.nombre AS club, ca.id AS categoria_id,
                          ca.nombre AS categoria
                     FROM registros_jugador r
                     JOIN equipos e ON e.id = r.equipo_id
                     JOIN clubes cl ON cl.id = e.club_id
                     JOIN grupos gr ON gr.id = e.grupo_id
                     JOIN categorias_temporada cat ON cat.id = gr.categoria_temporada_id
                     JOIN categorias ca ON ca.id = cat.categoria_id
                    WHERE r.persona_id = s.persona_id AND r.temporada_id = s.temporada_id
                    ORDER BY r.alta_en DESC, r.id
                    LIMIT 1) reg ON s.persona_id IS NOT NULL
            """;

    private static final String NOMBRE_PERSONA = "concat_ws(' ', pe.nombre, pe.apellido_paterno, pe.apellido_materno)";

    private static final Map<Reporte, Consulta> CONSULTAS = new EnumMap<>(Reporte.class);

    static {
        CONSULTAS.put(Reporte.PROGRAMACION, new Consulta("""
                SELECT p.id, p.inicio, c.nombre AS categoria, g.nombre AS grupo, 'Jornada ' || j.numero AS jornada,
                       l.nombre AS local, v.nombre AS visitante, k.nombre AS cancha, p.estado::text AS estado
                """ + PARTIDO + """
                  AND (CAST(:desde AS date) IS NULL OR (p.inicio""" + DIA + " >= CAST(:desde AS date))" + """

                  AND (CAST(:hasta AS date) IS NULL OR (p.inicio""" + DIA + " <= CAST(:hasta AS date))" + """

                  AND (CAST(:categoriaId AS uuid) IS NULL OR c.id = CAST(:categoriaId AS uuid))
                  AND (CAST(:canchaId AS uuid) IS NULL OR k.id = CAST(:canchaId AS uuid))
                """, "inicio, cancha, id"));

        CONSULTAS.put(Reporte.RESULTADOS, new Consulta("""
                SELECT r.id, 'Jornada ' || j.numero AS jornada, p.inicio, c.nombre AS categoria, g.nombre AS grupo,
                       l.nombre AS local, r.goles_local AS "golesLocal", r.goles_visitante AS "golesVisitante",
                       v.nombre AS visitante,
                       CASE WHEN r.penales_local IS NOT NULL THEN r.penales_local || '-' || r.penales_visitante END
                           AS penales,
                       r.origen::text AS origen, r.por_default AS "porDefault", j.numero
                """ + PARTIDO.replace(" FROM partidos p", " FROM resultados r\n JOIN partidos p ON p.id = r.partido_id") + """
                  AND r.vigente
                  AND (CAST(:temporadaId AS uuid) IS NULL OR t.id = CAST(:temporadaId AS uuid))
                  AND (CAST(:categoriaId AS uuid) IS NULL OR c.id = CAST(:categoriaId AS uuid))
                  AND (CAST(:grupoId AS uuid) IS NULL OR g.id = CAST(:grupoId AS uuid))
                  AND (CAST(:jornadaId AS uuid) IS NULL OR j.id = CAST(:jornadaId AS uuid))
                """, "numero, inicio, id"));

        CONSULTAS.put(Reporte.TABLA, new Consulta("""
                SELECT x.equipo_id AS id, t.nombre AS temporada, c.nombre AS categoria, g.nombre AS grupo,
                       x.posicion, x.equipo, x.pj, x.pg, x.pe, x.pp, x.gf, x.gc, x.dg, x.puntos,
                       t.fecha_inicio, c.orden
                  FROM grupos g
                  JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                  JOIN categorias c ON c.id = ct.categoria_id
                  JOIN temporadas t ON t.id = ct.temporada_id
                 CROSS JOIN LATERAL siglim.calcular_tabla(g.id) x
                 WHERE t.liga_id = :ligaId
                   AND (:todaLaLiga OR EXISTS (SELECT 1 FROM equipos e
                                                WHERE e.grupo_id = g.id AND e.club_id = ANY(:clubes)))
                   AND (CAST(:temporadaId AS uuid) IS NULL OR t.id = CAST(:temporadaId AS uuid))
                   AND (CAST(:categoriaId AS uuid) IS NULL OR c.id = CAST(:categoriaId AS uuid))
                   AND (CAST(:grupoId AS uuid) IS NULL OR g.id = CAST(:grupoId AS uuid))
                """, "fecha_inicio DESC, orden, grupo, posicion, id"));

        CONSULTAS.put(Reporte.CASTIGADOS, new Consulta("""
                SELECT s.id, """ + NOMBRE_PERSONA + """
                        AS jugador, reg.club, reg.equipo, reg.categoria,
                       s.tipo::text AS tipo, s.partidos, s.partidos_cumplidos AS "partidosCumplidos",
                       s.vigente_desde AS "vigenteDesde", s.vigente_hasta AS "vigenteHasta", a.numero AS articulo
                  FROM sanciones s
                  JOIN temporadas t ON t.id = s.temporada_id
                  LEFT JOIN personas pe ON pe.id = s.persona_id
                  LEFT JOIN resoluciones rs ON rs.id = s.resolucion_id
                  LEFT JOIN articulos a ON a.id = rs.articulo_id
                """ + REGISTRO_DE_LA_SANCION + """
                 CROSS JOIN LATERAL (SELECT coalesce(CAST(:vigenteEn AS date),
                                                     (now() AT TIME ZONE 'America/Mexico_City')::date) AS dia) f
                 WHERE t.liga_id = :ligaId
                   AND (:todaLaLiga OR reg.club_id = ANY(:clubes))
                   AND s.sujeto = 'JUGADOR' AND s.estado = 'VIGENTE'
                   AND s.tipo IN ('SUSPENSION_PARTIDOS', 'BAJA')
                   AND (s.partidos IS NULL OR s.partidos_cumplidos < s.partidos)
                   AND s.vigente_desde <= f.dia AND (s.vigente_hasta IS NULL OR s.vigente_hasta >= f.dia)
                   AND (CAST(:categoriaId AS uuid) IS NULL OR reg.categoria_id = CAST(:categoriaId AS uuid))
                   AND (CAST(:clubId AS uuid) IS NULL OR reg.club_id = CAST(:clubId AS uuid))
                """, "club, jugador, id"));

        CONSULTAS.put(Reporte.SANCIONES, new Consulta("""
                SELECT s.id, ex.folio, s.sujeto::text AS sujeto,
                       CASE s.sujeto WHEN 'JUGADOR' THEN """ + " " + NOMBRE_PERSONA + """
                                     WHEN 'EQUIPO' THEN e.nombre ELSE cz.nombre END AS nombre,
                       cz.nombre AS club, s.tipo::text AS tipo, s.estado::text AS estado,
                       s.vigente_desde AS "vigenteDesde", s.vigente_hasta AS "vigenteHasta", a.numero AS articulo
                  FROM sanciones s
                  JOIN temporadas t ON t.id = s.temporada_id
                  JOIN resoluciones rs ON rs.id = s.resolucion_id
                  JOIN expedientes ex ON ex.id = rs.expediente_id
                  LEFT JOIN articulos a ON a.id = rs.articulo_id
                  LEFT JOIN personas pe ON pe.id = s.persona_id
                  LEFT JOIN equipos e ON e.id = s.equipo_id
                """ + REGISTRO_DE_LA_SANCION + """
                 CROSS JOIN LATERAL (SELECT coalesce(s.club_id, e.club_id, reg.club_id) AS club_id) z
                  LEFT JOIN clubes cz ON cz.id = z.club_id
                 WHERE t.liga_id = :ligaId
                   AND (:todaLaLiga OR z.club_id = ANY(:clubes))
                   AND (CAST(:estado AS text) IS NULL OR s.estado::text = CAST(:estado AS text))
                   AND (CAST(:vigenteEn AS date) IS NULL OR (s.vigente_desde <= CAST(:vigenteEn AS date)
                        AND (s.vigente_hasta IS NULL OR s.vigente_hasta >= CAST(:vigenteEn AS date))))
                   AND (CAST(:articuloId AS uuid) IS NULL OR a.id = CAST(:articuloId AS uuid))
                """, "\"vigenteDesde\" DESC, folio, id"));

        CONSULTAS.put(Reporte.CEDULAS, new Consulta("""
                SELECT ce.id, p.inicio, l.nombre || ' vs ' || v.nombre AS partido, c.nombre AS categoria,
                       ce.estado::text AS estado, ac.nombre AS "arbitroCentral", ce.enviada_en AS "enviadaEn",
                       ce.plazo_vence_en AS "plazoVenceEn", ce.plazo_vencido AS "plazoVencido",
                       ce.aprobada_en AS "aprobadaEn"
                """ + PARTIDO.replace(" FROM partidos p", " FROM cedulas ce\n JOIN partidos p ON p.id = ce.partido_id")
                        .replace("WHERE t.liga_id", """
                         LEFT JOIN LATERAL (
                               SELECT concat_ws(' ', pe.nombre, pe.apellido_paterno, pe.apellido_materno) AS nombre
                                 FROM designaciones d
                                 JOIN arbitros ar ON ar.id = d.arbitro_id
                                 LEFT JOIN personas pe ON pe.id = ar.persona_id
                                WHERE d.partido_id = p.id AND d.vigente AND d.funcion = 'CENTRAL'
                                LIMIT 1) ac ON true
                        WHERE t.liga_id""") + """
                  AND (CAST(:partidoId AS uuid) IS NULL OR p.id = CAST(:partidoId AS uuid))
                  AND (CAST(:arbitroId AS uuid) IS NULL OR EXISTS (
                        SELECT 1 FROM designaciones d2
                         WHERE d2.partido_id = p.id AND d2.vigente AND d2.arbitro_id = CAST(:arbitroId AS uuid)))
                  AND (CAST(:desde AS date) IS NULL OR (p.inicio""" + DIA + " >= CAST(:desde AS date))" + """

                  AND (CAST(:hasta AS date) IS NULL OR (p.inicio""" + DIA + " <= CAST(:hasta AS date))" + """

                  AND (CAST(:estado AS text) IS NULL OR ce.estado::text = CAST(:estado AS text))
                """, "inicio, id"));

        CONSULTAS.put(Reporte.HISTORIAL, new Consulta("""
                SELECT x.id, x.fecha, x.sujeto, x.nombre, x.equipo, x.club, x.cambio, x.motivo
                  FROM (SELECT h.id::text AS id, h.cambiado_en AS fecha, 'JUGADOR' AS sujeto,
                               """ + NOMBRE_PERSONA + """
                                AS nombre, e.nombre AS equipo, cl.nombre AS club,
                               coalesce(h.estado_anterior::text || ' a ', '') || h.estado_nuevo::text AS cambio,
                               h.motivo, e.club_id, r.temporada_id
                          FROM registro_estado_historial h
                          JOIN registros_jugador r ON r.id = h.registro_id
                          JOIN equipos e ON e.id = r.equipo_id
                          JOIN clubes cl ON cl.id = e.club_id
                          LEFT JOIN personas pe ON pe.id = r.persona_id
                        UNION ALL
                        SELECT o.id::text, o.solicitada_en, 'EQUIPO', e.nombre, e.nombre, cl.nombre,
                               o.tipo::text || ' · ' || o.estado::text, o.observaciones, o.club_origen_id,
                               ct.temporada_id
                          FROM operaciones_equipo o
                          JOIN equipos e ON e.id = o.equipo_id
                          JOIN clubes cl ON cl.id = o.club_origen_id
                          JOIN grupos g ON g.id = e.grupo_id
                          JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id) x
                  JOIN temporadas t ON t.id = x.temporada_id
                 WHERE t.liga_id = :ligaId
                   AND (:todaLaLiga OR x.club_id = ANY(:clubes))
                   AND (CAST(:temporadaId AS uuid) IS NULL OR t.id = CAST(:temporadaId AS uuid))
                   AND (CAST(:clubId AS uuid) IS NULL OR x.club_id = CAST(:clubId AS uuid))
                """, "fecha DESC, id"));

        CONSULTAS.put(Reporte.ASCENSOS, new Consulta("""
                SELECT d.id, t.nombre AS temporada, e.nombre AS equipo, cl.nombre AS club, d.tipo::text AS tipo,
                       co.nombre AS "categoriaOrigen", cd.nombre AS "categoriaDestino",
                       d.posicion_final AS "posicionFinal", d.excluido, pm.estado::text AS "estadoPropuesta",
                       t.fecha_inicio, co.orden
                  FROM propuesta_movimiento_detalle d
                  JOIN propuestas_movimiento pm ON pm.id = d.propuesta_id
                  JOIN temporadas t ON t.id = pm.temporada_id
                  JOIN equipos e ON e.id = d.equipo_id
                  JOIN clubes cl ON cl.id = e.club_id
                  JOIN categorias co ON co.id = d.categoria_origen_id
                  JOIN categorias cd ON cd.id = d.categoria_destino_id
                 WHERE t.liga_id = :ligaId
                   AND (:todaLaLiga OR e.club_id = ANY(:clubes))
                   AND (CAST(:temporadaId AS uuid) IS NULL OR t.id = CAST(:temporadaId AS uuid))
                """, "fecha_inicio DESC, orden, tipo, \"posicionFinal\", id"));

        CONSULTAS.put(Reporte.USO_CANCHAS, new Consulta("""
                SELECT k.id::text || (p.inicio""" + DIA + """
                       ::text AS id, k.nombre AS cancha, (p.inicio""" + DIA + """
                        AS dia, count(*) AS partidos,
                       CAST(sum(extract(epoch FROM p.fin_bloque - p.inicio)) / 60 AS integer) AS "minutosOcupados",
                       min(p.inicio) AS "primerInicio", max(p.fin_bloque) AS "ultimoFin"
                """ + PARTIDO + """
                  AND p.estado <> 'CANCELADO'
                  AND (CAST(:desde AS date) IS NULL OR (p.inicio""" + DIA + " >= CAST(:desde AS date))" + """

                  AND (CAST(:hasta AS date) IS NULL OR (p.inicio""" + DIA + " <= CAST(:hasta AS date))" + """

                  AND (CAST(:canchaId AS uuid) IS NULL OR k.id = CAST(:canchaId AS uuid))
                 GROUP BY k.id, k.nombre, (p.inicio""" + DIA + """

                """, "dia, cancha, id"));

        CONSULTAS.put(Reporte.AUDITORIA, new Consulta("""
                SELECT au.id, au.ocurrido_en AS fecha, pf.nombre_mostrado AS usuario, au.modulo, au.accion,
                       au.entidad, au.entidad_id AS "entidadId", au.motivo
                  FROM auditoria au
                  LEFT JOIN perfiles pf ON pf.id = au.perfil_id
                 WHERE au.liga_id = :ligaId
                   AND :todaLaLiga
                   AND (CAST(:perfilId AS uuid) IS NULL OR au.perfil_id = CAST(:perfilId AS uuid))
                   AND (CAST(:accion AS text) IS NULL OR au.accion = CAST(:accion AS text))
                   AND (CAST(:modulo AS text) IS NULL OR au.modulo = CAST(:modulo AS text))
                   AND (CAST(:desde AS date) IS NULL OR (au.ocurrido_en""" + DIA + " >= CAST(:desde AS date))" + """

                   AND (CAST(:hasta AS date) IS NULL OR (au.ocurrido_en""" + DIA + " <= CAST(:hasta AS date))" + """

                """, "fecha DESC, id"));

        CONSULTAS.put(Reporte.ADEUDOS, new Consulta("""
                SELECT co.id, cl.nombre AS club, e.nombre AS equipo, co.tipo::text AS tipo, co.concepto, co.monto,
                       co.periodo_inicio AS "periodoInicio", co.fecha_limite AS "fechaLimite",
                       co.estado::text AS estado, pg.pagado_en AS "pagadoEn", pg.medio::text AS medio
                  FROM cobros co
                  JOIN clubes cl ON cl.id = co.club_id
                  LEFT JOIN equipos e ON e.id = co.equipo_id
                  LEFT JOIN pagos pg ON pg.cobro_id = co.id
                 WHERE co.liga_id = :ligaId
                   AND (:todaLaLiga OR co.club_id = ANY(:clubes))
                   AND (CAST(:clubId AS uuid) IS NULL OR co.club_id = CAST(:clubId AS uuid))
                   AND (CAST(:equipoId AS uuid) IS NULL OR co.equipo_id = CAST(:equipoId AS uuid))
                   AND (CAST(:estado AS text) IS NULL OR co.estado::text = CAST(:estado AS text))
                   AND (CAST(:desde AS date) IS NULL OR co.periodo_inicio >= CAST(:desde AS date))
                   AND (CAST(:hasta AS date) IS NULL OR co.periodo_inicio <= CAST(:hasta AS date))
                """, "club, \"fechaLimite\", id"));

        CONSULTAS.put(Reporte.ARBITROS, new Consulta("""
                SELECT d.id, """ + NOMBRE_PERSONA + """
                        AS arbitro, ca.nombre AS "clubArbitro", p.inicio,
                       l.nombre || ' vs ' || v.nombre AS partido, k.nombre AS cancha, d.funcion::text AS funcion,
                       d.automatica
                  FROM designaciones d
                  JOIN arbitros ar ON ar.id = d.arbitro_id
                  JOIN clubes ca ON ca.id = ar.club_id
                  LEFT JOIN personas pe ON pe.id = ar.persona_id
                  JOIN partidos p ON p.id = d.partido_id
                  JOIN equipos l ON l.id = p.equipo_local_id
                  JOIN equipos v ON v.id = p.equipo_visitante_id
                  JOIN canchas k ON k.id = p.cancha_id
                 WHERE ca.liga_id = :ligaId AND d.vigente
                   AND (:todaLaLiga OR ar.club_id = ANY(:clubes))
                   AND (CAST(:arbitroId AS uuid) IS NULL OR ar.id = CAST(:arbitroId AS uuid))
                   AND (CAST(:clubId AS uuid) IS NULL OR ar.club_id = CAST(:clubId AS uuid))
                   AND (CAST(:desde AS date) IS NULL OR (p.inicio""" + DIA + " >= CAST(:desde AS date))" + """

                   AND (CAST(:hasta AS date) IS NULL OR (p.inicio""" + DIA + " <= CAST(:hasta AS date))" + """

                """, "arbitro, inicio, id"));

        CONSULTAS.put(Reporte.AFILIACIONES, new Consulta("""
                SELECT af.id, t.nombre AS temporada, cl.nombre AS club, af.folio, af.estado::text AS estado,
                       (SELECT string_agg(ca.nombre, ', ' ORDER BY ca.orden)
                          FROM afiliacion_categorias ac JOIN categorias ca ON ca.id = ac.categoria_id
                         WHERE ac.afiliacion_id = af.id) AS categorias,
                       af.capturada_en AS "capturadaEn", af.resuelta_en AS "resueltaEn", t.fecha_inicio
                  FROM afiliaciones af
                  JOIN clubes cl ON cl.id = af.club_id
                  JOIN temporadas t ON t.id = af.temporada_id
                 WHERE t.liga_id = :ligaId
                   AND (:todaLaLiga OR af.club_id = ANY(:clubes))
                   AND (CAST(:temporadaId AS uuid) IS NULL OR t.id = CAST(:temporadaId AS uuid))
                   AND (CAST(:estado AS text) IS NULL OR af.estado::text = CAST(:estado AS text))
                   AND (CAST(:categoriaId AS uuid) IS NULL OR EXISTS (
                         SELECT 1 FROM afiliacion_categorias ac2
                          WHERE ac2.afiliacion_id = af.id AND ac2.categoria_id = CAST(:categoriaId AS uuid)))
                """, "fecha_inicio DESC, club, id"));
    }

    private final JdbcClient jdbc;

    ReporteRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Filas del reporte en el orden fijo del reporte, solo con las columnas del catálogo.
     *
     * @param filtros valores ya validados por el servicio: {@link UUID}, {@link LocalDate} o texto
     */
    List<Map<String, Object>> listar(Reporte reporte, UUID ligaId, Map<String, Object> filtros,
            AlcanceAutorizacion alcance, int limite, long desplazamiento) {
        Consulta consulta = CONSULTAS.get(reporte);
        List<Map<String, Object>> filas = parametros(jdbc.sql("SELECT * FROM (" + consulta.sql() + ") q ORDER BY "
                        + consulta.orden() + " LIMIT :limite OFFSET :desplazamiento"),
                reporte, ligaId, filtros, alcance)
                .param("limite", limite)
                .param("desplazamiento", desplazamiento)
                .query()
                .listOfRows();
        return filas.stream().map(fila -> soloColumnas(reporte, fila)).toList();
    }

    /** Total con la misma consulta y el mismo ámbito que {@link #listar}. */
    long contar(Reporte reporte, UUID ligaId, Map<String, Object> filtros, AlcanceAutorizacion alcance) {
        return parametros(jdbc.sql("SELECT count(*) FROM (" + CONSULTAS.get(reporte).sql() + ") q"),
                reporte, ligaId, filtros, alcance)
                .query(Long.class)
                .single();
    }

    private static StatementSpec parametros(StatementSpec sql, Reporte reporte, UUID ligaId,
            Map<String, Object> filtros, AlcanceAutorizacion alcance) {
        StatementSpec spec = sql.param("ligaId", ligaId)
                .param("todaLaLiga", alcance.todaLaLiga())
                .param("clubes", new SqlArrayValue("uuid", alcance.clubes().toArray()));
        for (String filtro : reporte.filtros().keySet()) {
            spec = spec.param(filtro, filtros.get(filtro));
        }
        return spec;
    }

    /** Deja solo las columnas del catálogo, en su orden, con las fechas en la zona de la liga. */
    private static Map<String, Object> soloColumnas(Reporte reporte, Map<String, Object> fila) {
        Map<String, Object> salida = new LinkedHashMap<>();
        for (Reporte.Columna columna : reporte.columnas()) {
            salida.put(columna.clave(), normalizar(fila.get(columna.clave())));
        }
        return salida;
    }

    private static Object normalizar(Object valor) {
        if (valor instanceof Timestamp instante) {
            return instante.toInstant().atZone(ZONA).toOffsetDateTime();
        }
        if (valor instanceof OffsetDateTime fecha) {
            return fecha.atZoneSameInstant(ZONA).toOffsetDateTime();
        }
        if (valor instanceof java.sql.Date dia) {
            return dia.toLocalDate();
        }
        return valor;
    }

    /** SQL del reporte sin orden ni paginación y el orden estable que se le aplica. */
    private record Consulta(String sql, String orden) {
    }
}

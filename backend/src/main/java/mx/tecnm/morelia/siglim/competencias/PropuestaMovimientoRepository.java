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
import mx.tecnm.morelia.siglim.competencias.CalculoMovimientos.Restricciones;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.TemporadaDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.CategoriaOmitidaDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.MovimientoDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.ReglasMovimientoDto;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lecturas y escrituras de la propuesta de ascensos y descensos (M-10, B-24.1): la temporada, sus
 * reglas vigentes, sus categorías con sus adyacentes y su único grupo, las restricciones de RN-052 de
 * cada equipo y la propuesta guardada con su detalle.
 *
 * <p>Los partidos pendientes de la fase regular los cuenta {@link LiguillaRepository#faseRegular(UUID)} y
 * la tabla final la da {@code partidos.TablaPosicionesService}: no se duplican aquí.
 *
 * <p>Refs: B-24.1, RF-069 a RF-075, RN-052, DEC-29, DEC-312 a DEC-316, ADR-0014
 */
@Repository
class PropuestaMovimientoRepository {

    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    private static final String TEMPORADA = """
            SELECT t.id, t.nombre, CAST(t.estado AS text) AS estado
              FROM temporadas t
             WHERE t.id = :temporada AND t.liga_id = :liga
            """;

    private static final String REGLAS = """
            SELECT p.id, p.version, p.es_demo, p.equipos_ascienden, p.equipos_descienden
            """;

    private static final String PROPUESTA = """
            SELECT pm.id, pm.temporada_id, t.nombre AS temporada_nombre, CAST(pm.estado AS text) AS estado,
                   pm.parametros_id, pm.generada_en, pm.generada_por, pg.nombre_mostrado AS generada_por_nombre,
                   pm.validada_en, pm.validada_por, pv.nombre_mostrado AS validada_por_nombre, pm.observaciones,
                   CAST(pm.categorias_omitidas AS text) AS categorias_omitidas
              FROM propuestas_movimiento pm
              JOIN temporadas t ON t.id = pm.temporada_id
              LEFT JOIN perfiles pg ON pg.id = pm.generada_por
              LEFT JOIN perfiles pv ON pv.id = pm.validada_por
            """;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    PropuestaMovimientoRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Temporada de la liga, sin bloqueo. */
    Optional<TemporadaDto> buscarTemporada(UUID ligaId, UUID temporadaId) {
        return jdbc.sql(TEMPORADA)
                .param("temporada", temporadaId)
                .param("liga", ligaId)
                .query(PropuestaMovimientoRepository::aTemporada)
                .optional();
    }

    /**
     * Temporada de la liga bloqueada hasta el fin de la transacción: dos generaciones simultáneas se hacen
     * una después de la otra y la segunda ve la propuesta ya creada.
     */
    Optional<TemporadaDto> bloquearTemporada(UUID ligaId, UUID temporadaId) {
        return jdbc.sql(TEMPORADA + " FOR UPDATE OF t")
                .param("temporada", temporadaId)
                .param("liga", ligaId)
                .query(PropuestaMovimientoRepository::aTemporada)
                .optional();
    }

    /** Estado de la propuesta {@code PROPUESTA} o {@code VALIDADA} de la temporada, si tiene una. */
    Optional<EstadoPropuestaMovimiento> estadoVigente(UUID temporadaId) {
        return jdbc.sql("""
                        SELECT CAST(estado AS text) FROM propuestas_movimiento
                         WHERE temporada_id = :temporada AND estado IN ('PROPUESTA', 'VALIDADA')
                        """)
                .param("temporada", temporadaId)
                .query((fila, numero) -> EstadoPropuestaMovimiento.valueOf(fila.getString(1)))
                .optional();
    }

    /** Versión vigente (la mayor) de los parámetros de la temporada, si tiene alguna (RF-069). */
    Optional<Reglas> reglasVigentes(UUID temporadaId) {
        return jdbc.sql(REGLAS + " FROM siglim.parametros_vigentes(:temporada) p WHERE p.id IS NOT NULL")
                .param("temporada", temporadaId)
                .query(PropuestaMovimientoRepository::aReglas)
                .optional();
    }

    /** Una versión de parámetros por su id: la que produjo la propuesta (RF-075). */
    Reglas reglas(UUID parametrosId) {
        return jdbc.sql(REGLAS + " FROM parametros_temporada p WHERE p.id = :id")
                .param("id", parametrosId)
                .query(PropuestaMovimientoRepository::aReglas)
                .single();
    }

    /**
     * Categorías de la temporada en el orden del catálogo, con su superior inmediata activa, cuántas
     * categorías activas la tienen como superior (y la primera de ellas) y cuántos grupos tiene en la
     * temporada (y el primero) (RF-069, DEC-16, DEC-312).
     */
    List<CategoriaTemporada> categorias(UUID ligaId, UUID temporadaId) {
        return jdbc.sql("""
                        SELECT c.id, c.nombre,
                               sup.id AS superior_id, sup.nombre AS superior_nombre,
                               (SELECT count(*) FROM categorias i
                                 WHERE i.categoria_superior_id = c.id AND i.activa) AS inferiores,
                               inf.id AS inferior_id, inf.nombre AS inferior_nombre,
                               (SELECT count(*) FROM grupos g WHERE g.categoria_temporada_id = ct.id) AS grupos,
                               (SELECT g.id FROM grupos g WHERE g.categoria_temporada_id = ct.id
                                 ORDER BY g.nombre, g.id LIMIT 1) AS grupo_id
                          FROM categorias_temporada ct
                          JOIN categorias c ON c.id = ct.categoria_id
                          LEFT JOIN categorias sup ON sup.id = c.categoria_superior_id AND sup.activa
                          LEFT JOIN LATERAL (
                                SELECT i.id, i.nombre FROM categorias i
                                 WHERE i.categoria_superior_id = c.id AND i.activa
                                 ORDER BY i.orden, i.id LIMIT 1) inf ON true
                         WHERE ct.temporada_id = :temporada AND c.liga_id = :liga
                         ORDER BY c.orden, c.nombre
                        """)
                .param("temporada", temporadaId)
                .param("liga", ligaId)
                .query((fila, numero) -> new CategoriaTemporada(
                        referencia(fila, "id", "nombre"),
                        referencia(fila, "superior_id", "superior_nombre"),
                        fila.getInt("inferiores"),
                        referencia(fila, "inferior_id", "inferior_nombre"),
                        fila.getInt("grupos"),
                        fila.getObject("grupo_id", UUID.class)))
                .list();
    }

    /**
     * Restricciones de RN-052 de cada equipo de la temporada, en una sola consulta (RF-071, DEC-312):
     * adeudos del equipo o de su club sin equipo, baja (estado o sanción de baja no revocada de la
     * temporada, al equipo o a su club) y equipo activo del mismo club en la categoría superior.
     */
    Map<UUID, Restricciones> restricciones(UUID temporadaId) {
        Map<UUID, Restricciones> mapa = new HashMap<>();
        jdbc.sql("""
                        SELECT e.id,
                               EXISTS (SELECT 1 FROM cobros co
                                        WHERE co.estado IN ('PENDIENTE', 'VENCIDO')
                                          AND (co.equipo_id = e.id
                                               OR (co.equipo_id IS NULL AND co.club_id = e.club_id))) AS adeudos,
                               (e.estado = 'BAJA'
                                OR EXISTS (SELECT 1 FROM sanciones s
                                            WHERE s.tipo = 'BAJA' AND s.estado <> 'REVOCADA'
                                              AND s.temporada_id = ct.temporada_id
                                              AND (s.equipo_id = e.id OR s.club_id = e.club_id))) AS baja,
                               EXISTS (SELECT 1 FROM equipos e2
                                         JOIN grupos g2 ON g2.id = e2.grupo_id
                                         JOIN categorias_temporada ct2 ON ct2.id = g2.categoria_temporada_id
                                        WHERE ct2.temporada_id = ct.temporada_id
                                          AND ct2.categoria_id = c.categoria_superior_id
                                          AND e2.club_id = e.club_id AND e2.estado = 'ACTIVO') AS club_arriba
                          FROM equipos e
                          JOIN grupos g ON g.id = e.grupo_id
                          JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                          JOIN categorias c ON c.id = ct.categoria_id
                         WHERE ct.temporada_id = :temporada
                        """)
                .param("temporada", temporadaId)
                .query((fila, numero) -> Map.entry(fila.getObject("id", UUID.class), new Restricciones(
                        fila.getBoolean("adeudos"), fila.getBoolean("baja"), fila.getBoolean("club_arriba"))))
                .list()
                .forEach(entrada -> mapa.put(entrada.getKey(), entrada.getValue()));
        return mapa;
    }

    /**
     * Crea la propuesta {@code PROPUESTA} con la versión de reglas usada y las categorías que no se
     * calcularon (RF-073, RF-075, DEC-316).
     */
    UUID insertarPropuesta(UUID temporadaId, UUID parametrosId, UUID generadaPor,
            List<CategoriaOmitidaDto> omitidas) {
        return jdbc.sql("""
                        INSERT INTO propuestas_movimiento (temporada_id, parametros_id, generada_por,
                                                           categorias_omitidas)
                        VALUES (:temporada, :parametros, :perfil, CAST(:omitidas AS jsonb))
                        RETURNING id
                        """)
                .param("temporada", temporadaId)
                .param("parametros", parametrosId)
                .param("perfil", generadaPor)
                .param("omitidas", json.writeValueAsString(omitidas))
                .query(UUID.class)
                .single();
    }

    /** Guarda un movimiento de la propuesta, incluido un excluido por RN-052 con su motivo. */
    void insertarMovimiento(UUID propuestaId, MovimientoDto movimiento) {
        jdbc.sql("""
                        INSERT INTO propuesta_movimiento_detalle (propuesta_id, equipo_id, tipo, categoria_origen_id,
                                                                  categoria_destino_id, posicion_final, excluido,
                                                                  motivo_exclusion)
                        VALUES (:propuesta, :equipo, CAST(:tipo AS siglim.tipo_movimiento), :origen, :destino,
                                :posicion, :excluido, :motivo)
                        """)
                .param("propuesta", propuestaId)
                .param("equipo", movimiento.equipo().id())
                .param("tipo", movimiento.tipo().name())
                .param("origen", movimiento.categoriaOrigen().id())
                .param("destino", movimiento.categoriaDestino().id())
                .param("posicion", movimiento.posicionFinal())
                .param("excluido", movimiento.excluido())
                .param("motivo", movimiento.motivoExclusion())
                .update();
    }

    /** Propuesta de una temporada de la liga, sin bloqueo. */
    Optional<PropuestaGuardada> buscarPropuesta(UUID ligaId, UUID propuestaId) {
        return jdbc.sql(PROPUESTA + " WHERE pm.id = :id AND t.liga_id = :liga")
                .param("id", propuestaId)
                .param("liga", ligaId)
                .query(this::aPropuesta)
                .optional();
    }

    /** Propuesta de la liga bloqueada hasta el fin de la transacción, para resolverla. */
    Optional<PropuestaGuardada> bloquearPropuesta(UUID ligaId, UUID propuestaId) {
        return jdbc.sql(PROPUESTA + " WHERE pm.id = :id AND t.liga_id = :liga FOR UPDATE OF pm")
                .param("id", propuestaId)
                .param("liga", ligaId)
                .query(this::aPropuesta)
                .optional();
    }

    /** Propuestas de la temporada, de la más reciente a la más antigua. */
    List<PropuestaGuardada> propuestasDeTemporada(UUID temporadaId) {
        return jdbc.sql(PROPUESTA + " WHERE pm.temporada_id = :temporada ORDER BY pm.generada_en DESC, pm.id")
                .param("temporada", temporadaId)
                .query(this::aPropuesta)
                .list();
    }

    /**
     * Movimientos de la propuesta: por categoría en el orden del catálogo, primero los ascensos y luego los
     * descensos, cada grupo por posición final.
     */
    List<MovimientoDto> movimientos(UUID propuestaId) {
        return jdbc.sql("""
                        SELECT d.equipo_id, e.nombre AS equipo_nombre, CAST(d.tipo AS text) AS tipo,
                               d.categoria_origen_id, co.nombre AS origen_nombre,
                               d.categoria_destino_id, cd.nombre AS destino_nombre,
                               d.posicion_final, d.excluido, d.motivo_exclusion
                          FROM propuesta_movimiento_detalle d
                          JOIN equipos e ON e.id = d.equipo_id
                          JOIN categorias co ON co.id = d.categoria_origen_id
                          JOIN categorias cd ON cd.id = d.categoria_destino_id
                         WHERE d.propuesta_id = :propuesta
                         ORDER BY co.orden, co.nombre, d.tipo, d.posicion_final, d.equipo_id
                        """)
                .param("propuesta", propuestaId)
                .query((fila, numero) -> new MovimientoDto(
                        referencia(fila, "equipo_id", "equipo_nombre"),
                        TipoMovimiento.valueOf(fila.getString("tipo")),
                        referencia(fila, "categoria_origen_id", "origen_nombre"),
                        referencia(fila, "categoria_destino_id", "destino_nombre"),
                        fila.getInt("posicion_final"),
                        fila.getBoolean("excluido"),
                        fila.getString("motivo_exclusion")))
                .list();
    }

    /**
     * Resuelve una propuesta que sigue {@code PROPUESTA}.
     *
     * @return filas afectadas: 0 si cambió de estado mientras tanto
     */
    int resolver(UUID propuestaId, EstadoPropuestaMovimiento estado, UUID perfil, String motivo) {
        return jdbc.sql("""
                        UPDATE propuestas_movimiento
                           SET estado = CAST(:estado AS siglim.estado_propuesta), validada_por = :perfil,
                               validada_en = now(), observaciones = :motivo
                         WHERE id = :id AND estado = 'PROPUESTA'
                        """)
                .param("estado", estado.name())
                .param("perfil", perfil)
                .param("motivo", motivo)
                .param("id", propuestaId)
                .update();
    }

    private static TemporadaDto aTemporada(ResultSet fila, int numero) throws SQLException {
        return new TemporadaDto(fila.getObject("id", UUID.class), fila.getString("nombre"),
                EstadoTemporada.valueOf(fila.getString("estado")));
    }

    private static Reglas aReglas(ResultSet fila, int numero) throws SQLException {
        return new Reglas(fila.getObject("id", UUID.class), new ReglasMovimientoDto(fila.getInt("version"),
                fila.getBoolean("es_demo"), fila.getInt("equipos_ascienden"), fila.getInt("equipos_descienden")));
    }

    private PropuestaGuardada aPropuesta(ResultSet fila, int numero) throws SQLException {
        return new PropuestaGuardada(fila.getObject("id", UUID.class),
                referencia(fila, "temporada_id", "temporada_nombre"),
                EstadoPropuestaMovimiento.valueOf(fila.getString("estado")),
                fila.getObject("parametros_id", UUID.class),
                referencia(fila, "generada_por", "generada_por_nombre"),
                aZona(fila.getObject("generada_en", OffsetDateTime.class)),
                referencia(fila, "validada_por", "validada_por_nombre"),
                aZona(fila.getObject("validada_en", OffsetDateTime.class)),
                fila.getString("observaciones"),
                List.of(json.readValue(fila.getString("categorias_omitidas"), CategoriaOmitidaDto[].class)));
    }

    private static OffsetDateTime aZona(OffsetDateTime valor) {
        return valor == null ? null : valor.atZoneSameInstant(ZONA_DE_NEGOCIO).toOffsetDateTime();
    }

    private static ReferenciaDto referencia(ResultSet fila, String columnaId, String columnaNombre)
            throws SQLException {
        UUID id = fila.getObject(columnaId, UUID.class);
        return id == null ? null : new ReferenciaDto(id, fila.getString(columnaNombre));
    }

    /** Versión de los parámetros con sus reglas de ascenso y descenso. */
    record Reglas(UUID id, ReglasMovimientoDto dto) {
    }

    /**
     * Categoría de la temporada con sus adyacentes y sus grupos.
     *
     * @param inferiores cuántas categorías activas la tienen como superior; {@code inferior} es la primera
     * @param grupos     cuántos grupos tiene en la temporada; {@code grupoId} es el primero
     */
    record CategoriaTemporada(ReferenciaDto categoria, ReferenciaDto superior, int inferiores,
                              ReferenciaDto inferior, int grupos, UUID grupoId) {
    }

    /** Fila de {@code propuestas_movimiento} con los nombres de su temporada y de los perfiles. */
    record PropuestaGuardada(UUID id, ReferenciaDto temporada, EstadoPropuestaMovimiento estado,
                             UUID parametrosId, ReferenciaDto generadaPor, OffsetDateTime generadaEn,
                             ReferenciaDto validadaPor, OffsetDateTime validadaEn, String observaciones,
                             List<CategoriaOmitidaDto> categoriasOmitidas) {
    }
}

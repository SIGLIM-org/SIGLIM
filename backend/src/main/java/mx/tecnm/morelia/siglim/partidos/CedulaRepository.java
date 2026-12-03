package mx.tecnm.morelia.siglim.partidos;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.partidos.CedulaDto.EventoDto;
import mx.tecnm.morelia.siglim.partidos.CedulaDto.IncidenciaDto;
import mx.tecnm.morelia.siglim.partidos.CedulaDto.InvolucradoDto;
import mx.tecnm.morelia.siglim.partidos.CedulaDto.JugadorAlineadoDto;
import mx.tecnm.morelia.siglim.partidos.CedulaDto.TipoIncidenciaDto;
import mx.tecnm.morelia.siglim.partidos.CedulaDto.MarcadorDto;
import mx.tecnm.morelia.siglim.partidos.CedulaDto.PartidoDto;
import mx.tecnm.morelia.siglim.partidos.CedulaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.stereotype.Repository;

/**
 * Lecturas y escrituras de la cédula (M-08.2): captura (H-16), validación, resultado oficial y bandeja
 * (H-17.1).
 *
 * <p>Todo se acota a la liga por la cadena {@code partido → jornada → grupo → categoría de la
 * temporada → temporada}. Las consultas corren en la transacción del servicio con su contexto de
 * usuario y RLS (ADR-0014). Los triggers {@code tg_cedulas_validar}, {@code tg_alineaciones_validar}
 * y {@code tg_cedula_en_captura} repiten las reglas como última garantía.
 *
 * <p>Refs: H-16.1, H-17.1, H-17.2, RF-019, RF-020, RF-025, RF-047, RF-048, RF-110, RF-123, RF-124, RF-126, VAL-009,
 * DEC-222, DEC-224, DEC-226, DEC-227, DEC-228, ADR-0014
 */
@Repository
class CedulaRepository {

    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    private static final String NOMBRE_COMPLETO = "concat_ws(' ', pe.nombre, pe.apellido_paterno, pe.apellido_materno)";

    private static final String PARTIDO_DE_LA_LIGA = """
              FROM partidos p
              JOIN jornadas j ON j.id = p.jornada_id
              JOIN grupos g ON g.id = j.grupo_id
              JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
              JOIN temporadas t ON t.id = ct.temporada_id
            """;

    /**
     * Plazo vencido efectivo (DEC-224): la marca guardada, o el fin del plazo ya pasado con la cédula
     * todavía pendiente de validación. Así la bandeja y la aprobación de la Comisión no dependen de la hora
     * del cron, una cédula devuelta o aprobada después de su plazo no sale como vencida y la aprobada por
     * la Comisión la conserva por la marca.
     */
    static final String PLAZO_VENCIDO = "(c.plazo_vencido OR (c.estado = 'PENDIENTE_VALIDACION'"
            + " AND coalesce(c.plazo_vence_en <= now(), false)))";

    /** El árbitro central vigente del partido es la persona del perfil {@code :perfil} (como el trigger). */
    private static final String ES_CENTRAL = """
            EXISTS (SELECT 1 FROM designaciones d
                      JOIN arbitros a ON a.id = d.arbitro_id
                      JOIN perfiles pf ON pf.persona_id = a.persona_id
                     WHERE d.partido_id = p.id AND d.vigente AND d.funcion = 'CENTRAL' AND pf.id = :perfil)
            """;

    private final JdbcClient jdbc;

    CedulaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Partido de la liga con sus equipos y su temporada, bloqueado para abrir la cédula. */
    Optional<PartidoCedula> bloquearPartido(UUID ligaId, UUID partidoId) {
        return jdbc.sql("SELECT p.id, p.estado, p.equipo_local_id, p.equipo_visitante_id, ct.temporada_id"
                        + PARTIDO_DE_LA_LIGA
                        + " WHERE p.id = :partido AND t.liga_id = :liga FOR UPDATE OF p")
                .param("partido", partidoId)
                .param("liga", ligaId)
                .query((fila, numero) -> new PartidoCedula(
                        fila.getObject("id", UUID.class),
                        EstadoPartido.valueOf(fila.getString("estado")),
                        fila.getObject("equipo_local_id", UUID.class),
                        fila.getObject("equipo_visitante_id", UUID.class),
                        fila.getObject("temporada_id", UUID.class)))
                .optional();
    }

    /**
     * Si el partido es de una llave de la liguilla ({@code partidos.llave_id}, B-25.2): ahí un empate se
     * define por penales (DEC-297).
     */
    boolean partidoDeLlave(UUID partidoId) {
        return jdbc.sql("SELECT llave_id IS NOT NULL FROM partidos WHERE id = :partido")
                .param("partido", partidoId)
                .query(Boolean.class)
                .optional()
                .orElse(false);
    }

    /** Si el partido existe en la liga, aunque no se bloquee. */
    boolean existePartido(UUID ligaId, UUID partidoId) {
        return jdbc.sql("SELECT count(*)" + PARTIDO_DE_LA_LIGA + " WHERE p.id = :partido AND t.liga_id = :liga")
                .param("partido", partidoId)
                .param("liga", ligaId)
                .query(Long.class)
                .single() > 0;
    }

    /** Cédula del partido, si ya se abrió. */
    Optional<UUID> cedulaDePartido(UUID partidoId) {
        return jdbc.sql("SELECT id FROM cedulas WHERE partido_id = :partido")
                .param("partido", partidoId)
                .query(UUID.class)
                .optional();
    }

    /**
     * Abre la cédula {@code EN_CAPTURA}. Si otra petición la abrió al mismo tiempo, no inserta nada
     * ({@code UNIQUE (partido_id)}) y devuelve vacío.
     */
    Optional<UUID> insertar(UUID partidoId, UUID capturistaId) {
        return jdbc.sql("""
                        INSERT INTO cedulas (partido_id, capturista_id)
                        VALUES (:partido, :capturista)
                        ON CONFLICT (partido_id) DO NOTHING
                        RETURNING id
                        """)
                .param("partido", partidoId)
                .param("capturista", capturistaId)
                .query(UUID.class)
                .optional();
    }

    /** Cédula de la liga con su estado y los datos de su partido, bloqueada para modificarla. */
    Optional<CedulaBloqueada> bloquear(UUID ligaId, UUID cedulaId) {
        return datosDeCedula(ligaId, cedulaId, " FOR UPDATE OF c");
    }

    /** Los mismos datos sin bloquear, para consultas de solo lectura. */
    Optional<CedulaBloqueada> datosDeCedula(UUID ligaId, UUID cedulaId) {
        return datosDeCedula(ligaId, cedulaId, "");
    }

    private Optional<CedulaBloqueada> datosDeCedula(UUID ligaId, UUID cedulaId, String bloqueo) {
        return jdbc.sql("""
                        SELECT c.id, c.estado, p.id AS partido_id, p.equipo_local_id, p.equipo_visitante_id,
                               ct.temporada_id
                          FROM cedulas c
                          JOIN partidos p ON p.id = c.partido_id
                          JOIN jornadas j ON j.id = p.jornada_id
                          JOIN grupos g ON g.id = j.grupo_id
                          JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                          JOIN temporadas t ON t.id = ct.temporada_id
                         WHERE c.id = :cedula AND t.liga_id = :liga
                        """ + bloqueo)
                .param("cedula", cedulaId)
                .param("liga", ligaId)
                .query((fila, numero) -> new CedulaBloqueada(
                        fila.getObject("id", UUID.class),
                        EstadoCedula.valueOf(fila.getString("estado")),
                        fila.getObject("partido_id", UUID.class),
                        fila.getObject("equipo_local_id", UUID.class),
                        fila.getObject("equipo_visitante_id", UUID.class),
                        fila.getObject("temporada_id", UUID.class)))
                .optional();
    }

    /**
     * Registros que se pueden proponer para la alineación (H-16.3, DEC-172): los de los dos equipos del
     * partido y los del mismo club en la categoría inmediata inferior (RF-110), de la temporada del
     * partido, salvo {@code RECHAZADO} y {@code BAJA}. Cada uno con el equipo del partido con el que
     * jugaría; su elegibilidad la decide el servicio con la misma regla de la alineación.
     */
    List<Candidato> candidatos(UUID cedulaId, UUID temporadaId) {
        return jdbc.sql("""
                        SELECT r.id AS registro_id, e.id AS equipo_registro_id, e.nombre AS equipo_registro_nombre,
                               CASE WHEN r.equipo_id IN (p.equipo_local_id, p.equipo_visitante_id) THEN r.equipo_id
                                    WHEN e.club_id = el.club_id THEN p.equipo_local_id
                                    ELSE p.equipo_visitante_id END AS equipo_partido_id
                          FROM cedulas c
                          JOIN partidos p ON p.id = c.partido_id
                          JOIN equipos el ON el.id = p.equipo_local_id
                          JOIN equipos ev ON ev.id = p.equipo_visitante_id
                          JOIN registros_jugador r ON r.temporada_id = :temporada
                          JOIN equipos e ON e.id = r.equipo_id
                         WHERE c.id = :cedula
                           AND r.estado NOT IN ('RECHAZADO', 'BAJA')
                           AND (r.equipo_id IN (p.equipo_local_id, p.equipo_visitante_id)
                                OR (e.club_id IN (el.club_id, ev.club_id)
                                    AND (SELECT cat.categoria_superior_id FROM categorias cat
                                          WHERE cat.id = siglim.categoria_de_equipo(e.id))
                                        = siglim.categoria_de_equipo(p.equipo_local_id)))
                        """)
                .param("cedula", cedulaId)
                .param("temporada", temporadaId)
                .query((fila, numero) -> new Candidato(
                        fila.getObject("registro_id", UUID.class),
                        fila.getObject("equipo_partido_id", UUID.class),
                        new ReferenciaDto(fila.getObject("equipo_registro_id", UUID.class),
                                fila.getString("equipo_registro_nombre"))))
                .list();
    }

    /** La cédula completa para la respuesta. */
    Optional<CedulaDto> buscar(UUID cedulaId) {
        Optional<CedulaDto> cedula = jdbc.sql("""
                        SELECT c.id, c.estado, c.goles_local, c.goles_visitante, c.penales_local, c.penales_visitante,
                               c.observaciones, c.enviada_en, c.plazo_vence_en, c.creado_en, c.actualizado_en,
                               c.devuelta_observaciones, c.aprobada_en, c.aprobada_por_comision,
                        """ + PLAZO_VENCIDO + " AS plazo_vencido_efectivo," + """
                               c.capturista_id, cap.nombre_mostrado AS capturista_nombre,
                               c.aprobada_por, apr.nombre_mostrado AS aprobada_por_nombre,
                               p.id AS partido_id, p.inicio, p.estado AS partido_estado,
                               el.id AS local_id, el.nombre AS local_nombre,
                               ev.id AS visitante_id, ev.nombre AS visitante_nombre,
                               np.id AS no_presentado_id, np.nombre AS no_presentado_nombre,
                               coalesce((siglim.parametros_vigentes(ct.temporada_id)).es_demo, false) AS parametros_demo
                          FROM cedulas c
                          JOIN partidos p ON p.id = c.partido_id
                          JOIN jornadas j ON j.id = p.jornada_id
                          JOIN grupos g ON g.id = j.grupo_id
                          JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                          JOIN equipos el ON el.id = p.equipo_local_id
                          JOIN equipos ev ON ev.id = p.equipo_visitante_id
                          LEFT JOIN equipos np ON np.id = c.no_presentado_equipo_id
                          LEFT JOIN perfiles cap ON cap.id = c.capturista_id
                          LEFT JOIN perfiles apr ON apr.id = c.aprobada_por
                         WHERE c.id = :cedula
                        """)
                .param("cedula", cedulaId)
                .query((fila, numero) -> aCedula(fila))
                .optional();
        return cedula.map(datos -> new CedulaDto(datos.id(), datos.partido(), datos.estado(), datos.capturista(),
                datos.marcador(), alineaciones(cedulaId), eventos(cedulaId), incidencias(cedulaId),
                datos.observaciones(), datos.enviadaEn(), datos.plazoVenceEn(), datos.devueltaObservaciones(),
                datos.plazoVencido(), datos.aprobadaPor(), datos.aprobadaEn(), datos.aprobadaPorComision(),
                datos.creadoEn(), datos.actualizadoEn()));
    }

    /** Eventos de la cédula por minuto; los que no lo tienen, al final. */
    List<EventoDto> eventos(UUID cedulaId) {
        return jdbc.sql("""
                        SELECT ev.id, ev.tipo, ev.minuto, ev.equipo_id, ev.observaciones,
                               a.id AS sale_id, concat_ws(' ', ps.nombre, ps.apellido_paterno, ps.apellido_materno) AS sale_nombre,
                               ae.id AS entra_id, concat_ws(' ', pe.nombre, pe.apellido_paterno, pe.apellido_materno) AS entra_nombre
                          FROM eventos_cedula ev
                          JOIN alineaciones a ON a.id = ev.alineacion_id
                          JOIN registros_jugador rs ON rs.id = a.registro_jugador_id
                          JOIN personas ps ON ps.id = rs.persona_id
                          LEFT JOIN alineaciones ae ON ae.id = ev.alineacion_entra_id
                          LEFT JOIN registros_jugador re ON re.id = ae.registro_jugador_id
                          LEFT JOIN personas pe ON pe.id = re.persona_id
                         WHERE ev.cedula_id = :cedula
                         ORDER BY ev.minuto NULLS LAST, ev.id
                        """)
                .param("cedula", cedulaId)
                .query((fila, numero) -> {
                    UUID entra = fila.getObject("entra_id", UUID.class);
                    return new EventoDto(
                            fila.getObject("id", UUID.class),
                            TipoEventoCedula.valueOf(fila.getString("tipo")),
                            fila.getObject("minuto", Integer.class),
                            fila.getObject("equipo_id", UUID.class),
                            new ReferenciaDto(fila.getObject("sale_id", UUID.class), fila.getString("sale_nombre")),
                            entra == null ? null : new ReferenciaDto(entra, fila.getString("entra_nombre")),
                            fila.getString("observaciones"));
                })
                .list();
    }

    /** Incidencias de la cédula por minuto, con su tipo y sus involucrados. */
    List<IncidenciaDto> incidencias(UUID cedulaId) {
        Map<UUID, List<InvolucradoDto>> involucrados = new HashMap<>();
        jdbc.sql("SELECT ii.incidencia_id, ii.persona_id, ii.equipo_id,"
                        + " coalesce(e.nombre, " + NOMBRE_COMPLETO + ") AS nombre"
                        + """
                           FROM incidencia_involucrados ii
                           JOIN incidencias i ON i.id = ii.incidencia_id
                           LEFT JOIN personas pe ON pe.id = ii.persona_id
                           LEFT JOIN equipos e ON e.id = ii.equipo_id
                          WHERE i.cedula_id = :cedula
                          ORDER BY ii.equipo_id NULLS LAST, nombre
                         """)
                .param("cedula", cedulaId)
                .query((fila, numero) -> Map.entry(fila.getObject("incidencia_id", UUID.class), new InvolucradoDto(
                        fila.getObject("persona_id", UUID.class),
                        fila.getObject("equipo_id", UUID.class),
                        fila.getString("nombre"))))
                .list()
                .forEach(par -> involucrados.computeIfAbsent(par.getKey(), clave -> new ArrayList<>()).add(par.getValue()));
        return jdbc.sql("""
                        SELECT i.id, i.minuto, i.descripcion, t.id AS tipo_id, t.nombre AS tipo_nombre, t.abre_expediente
                          FROM incidencias i
                          JOIN tipos_incidencia t ON t.id = i.tipo_incidencia_id
                         WHERE i.cedula_id = :cedula
                         ORDER BY i.minuto NULLS LAST, i.id
                        """)
                .param("cedula", cedulaId)
                .query((fila, numero) -> {
                    UUID id = fila.getObject("id", UUID.class);
                    return new IncidenciaDto(id,
                            new TipoIncidenciaDto(fila.getLong("tipo_id"), fila.getString("tipo_nombre"),
                                    fila.getBoolean("abre_expediente")),
                            fila.getObject("minuto", Integer.class),
                            fila.getString("descripcion"),
                            List.copyOf(involucrados.getOrDefault(id, List.of())));
                })
                .list();
    }

    /** Equipo de una fila de alineación de la cédula; vacío si la fila no es de esta cédula. */
    Optional<UUID> equipoDeAlineacion(UUID cedulaId, UUID alineacionId) {
        return jdbc.sql("SELECT equipo_id FROM alineaciones WHERE id = :alineacion AND cedula_id = :cedula")
                .param("alineacion", alineacionId)
                .param("cedula", cedulaId)
                .query(UUID.class)
                .optional();
    }

    void insertarEvento(UUID cedulaId, TipoEventoCedula tipo, Integer minuto, UUID equipoId, UUID alineacionId,
            UUID alineacionEntraId, String observaciones) {
        jdbc.sql("""
                        INSERT INTO eventos_cedula (cedula_id, tipo, minuto, equipo_id, alineacion_id,
                                                    alineacion_entra_id, observaciones)
                        VALUES (:cedula, CAST(:tipo AS siglim.tipo_evento_cedula), :minuto, :equipo, :alineacion,
                                :entra, :observaciones)
                        """)
                .param("cedula", cedulaId)
                .param("tipo", tipo.name())
                .param("minuto", minuto)
                .param("equipo", equipoId)
                .param("alineacion", alineacionId)
                .param("entra", alineacionEntraId)
                .param("observaciones", observaciones)
                .update();
    }

    /** Quita el evento de la cédula; devuelve cuántas filas borró (0 si no es de esta cédula). */
    int eliminarEvento(UUID cedulaId, UUID eventoId) {
        return jdbc.sql("DELETE FROM eventos_cedula WHERE id = :evento AND cedula_id = :cedula")
                .param("evento", eventoId)
                .param("cedula", cedulaId)
                .update();
    }

    /** Tipos de incidencia activos de la liga, por nombre (H-16.3, DEC-172). */
    List<TipoIncidenciaDto> tiposIncidenciaActivos(UUID ligaId) {
        return jdbc.sql("""
                        SELECT id, nombre, abre_expediente FROM tipos_incidencia
                         WHERE liga_id = :liga AND activo
                         ORDER BY nombre, id
                        """)
                .param("liga", ligaId)
                .query((fila, numero) -> new TipoIncidenciaDto(fila.getLong("id"), fila.getString("nombre"),
                        fila.getBoolean("abre_expediente")))
                .list();
    }

    /** Tipo de incidencia activo de la liga, o vacío. */
    Optional<TipoIncidenciaDto> tipoIncidenciaActivo(UUID ligaId, long tipoId) {
        return jdbc.sql("""
                        SELECT id, nombre, abre_expediente FROM tipos_incidencia
                         WHERE id = :tipo AND liga_id = :liga AND activo
                        """)
                .param("tipo", tipoId)
                .param("liga", ligaId)
                .query((fila, numero) -> new TipoIncidenciaDto(fila.getLong("id"), fila.getString("nombre"),
                        fila.getBoolean("abre_expediente")))
                .optional();
    }

    /** Personas de los jugadores alineados en la cédula. */
    Set<UUID> personasAlineadas(UUID cedulaId) {
        return new HashSet<>(jdbc.sql("""
                        SELECT r.persona_id FROM alineaciones a
                          JOIN registros_jugador r ON r.id = a.registro_jugador_id
                         WHERE a.cedula_id = :cedula
                        """)
                .param("cedula", cedulaId)
                .query(UUID.class)
                .list());
    }

    UUID insertarIncidencia(UUID cedulaId, long tipoId, Integer minuto, String descripcion) {
        return jdbc.sql("""
                        INSERT INTO incidencias (cedula_id, tipo_incidencia_id, minuto, descripcion)
                        VALUES (:cedula, :tipo, :minuto, :descripcion)
                        RETURNING id
                        """)
                .param("cedula", cedulaId)
                .param("tipo", tipoId)
                .param("minuto", minuto)
                .param("descripcion", descripcion)
                .query(UUID.class)
                .single();
    }

    void insertarInvolucrado(UUID incidenciaId, UUID personaId, UUID equipoId) {
        jdbc.sql("""
                        INSERT INTO incidencia_involucrados (incidencia_id, persona_id, equipo_id)
                        VALUES (:incidencia, :persona, :equipo)
                        """)
                .param("incidencia", incidenciaId)
                .param("persona", personaId)
                .param("equipo", equipoId)
                .update();
    }

    void guardarObservaciones(UUID cedulaId, String observaciones) {
        jdbc.sql("UPDATE cedulas SET observaciones = :observaciones, actualizado_en = now() WHERE id = :id")
                .param("id", cedulaId)
                .param("observaciones", observaciones)
                .update();
    }

    /** Lo que revisa el envío (VAL-020): marcador, equipo no presentado y jugadores por equipo. */
    DatosEnvio datosEnvio(UUID cedulaId) {
        return jdbc.sql("""
                        SELECT c.goles_local IS NOT NULL AND c.goles_visitante IS NOT NULL AS con_marcador,
                               c.no_presentado_equipo_id,
                               el.nombre AS local_nombre, ev.nombre AS visitante_nombre,
                               (SELECT count(*) FROM alineaciones a
                                 WHERE a.cedula_id = c.id AND a.equipo_id = p.equipo_local_id) AS jugadores_local,
                               (SELECT count(*) FROM alineaciones a
                                 WHERE a.cedula_id = c.id AND a.equipo_id = p.equipo_visitante_id) AS jugadores_visitante
                          FROM cedulas c
                          JOIN partidos p ON p.id = c.partido_id
                          JOIN equipos el ON el.id = p.equipo_local_id
                          JOIN equipos ev ON ev.id = p.equipo_visitante_id
                         WHERE c.id = :cedula
                        """)
                .param("cedula", cedulaId)
                .query((fila, numero) -> new DatosEnvio(
                        fila.getBoolean("con_marcador"),
                        fila.getObject("no_presentado_equipo_id", UUID.class),
                        fila.getString("local_nombre"),
                        fila.getString("visitante_nombre"),
                        fila.getLong("jugadores_local"),
                        fila.getLong("jugadores_visitante")))
                .single();
    }

    /**
     * Pasa la cédula a {@code PENDIENTE_VALIDACION}. {@code tg_cedulas_validar} repite VAL-020 y fija
     * {@code enviada_en} y {@code plazo_vence_en} con los parámetros vigentes de la temporada.
     *
     * @return el fin del plazo de validación
     */
    OffsetDateTime enviar(UUID cedulaId) {
        return jdbc.sql("""
                        UPDATE cedulas SET estado = 'PENDIENTE_VALIDACION', actualizado_en = now()
                         WHERE id = :id
                        RETURNING plazo_vence_en
                        """)
                .param("id", cedulaId)
                .query(OffsetDateTime.class)
                .single();
    }

    /** Jugadores alineados, por equipo, titulares primero y por número de playera. */
    List<JugadorAlineadoDto> alineaciones(UUID cedulaId) {
        return jdbc.sql("SELECT a.id, a.registro_jugador_id, r.persona_id, a.equipo_id, a.numero_playera, a.titular,"
                        + " a.categoria_superior, " + NOMBRE_COMPLETO + " AS nombre"
                        + """
                           FROM alineaciones a
                           JOIN cedulas c ON c.id = a.cedula_id
                           JOIN partidos p ON p.id = c.partido_id
                           JOIN registros_jugador r ON r.id = a.registro_jugador_id
                           JOIN personas pe ON pe.id = r.persona_id
                          WHERE a.cedula_id = :cedula
                          ORDER BY (a.equipo_id = p.equipo_local_id) DESC, a.titular DESC,
                                   a.numero_playera NULLS LAST, nombre, a.id
                         """)
                .param("cedula", cedulaId)
                .query((fila, numero) -> new JugadorAlineadoDto(
                        fila.getObject("id", UUID.class),
                        fila.getObject("registro_jugador_id", UUID.class),
                        fila.getObject("persona_id", UUID.class),
                        fila.getString("nombre"),
                        fila.getObject("equipo_id", UUID.class),
                        fila.getObject("numero_playera", Integer.class),
                        fila.getBoolean("titular"),
                        fila.getBoolean("categoria_superior")))
                .list();
    }

    /**
     * Datos para validar la elegibilidad de los registros pedidos (RF-019, RF-020, RF-110): estado,
     * temporada, equipo, club y categoría del registro, nombre del jugador y si tiene una sanción
     * vigente que le impida jugar. Solo registros de la liga; los demás no vienen en el mapa.
     */
    Map<UUID, RegistroAlineable> registros(UUID ligaId, Collection<UUID> registroIds) {
        if (registroIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, RegistroAlineable> resultado = new HashMap<>();
        jdbc.sql("SELECT r.id, r.estado, r.temporada_id, r.equipo_id, e.club_id,"
                        + " siglim.categoria_de_equipo(r.equipo_id) AS categoria_id, cat.categoria_superior_id, "
                        + NOMBRE_COMPLETO + " AS nombre,"
                        + """
                                EXISTS (SELECT 1 FROM sanciones s
                                         WHERE s.persona_id = r.persona_id AND s.estado = 'VIGENTE'
                                           AND s.tipo IN ('SUSPENSION_PARTIDOS', 'BAJA')) AS sancionado
                           FROM registros_jugador r
                           JOIN equipos e ON e.id = r.equipo_id
                           JOIN temporadas t ON t.id = r.temporada_id
                           JOIN personas pe ON pe.id = r.persona_id
                           LEFT JOIN categorias cat ON cat.id = siglim.categoria_de_equipo(r.equipo_id)
                          WHERE r.id IN (:registros) AND t.liga_id = :liga
                         """)
                .param("registros", registroIds)
                .param("liga", ligaId)
                .query((fila, numero) -> new RegistroAlineable(
                        fila.getObject("id", UUID.class),
                        fila.getString("estado"),
                        fila.getObject("temporada_id", UUID.class),
                        fila.getObject("equipo_id", UUID.class),
                        fila.getObject("club_id", UUID.class),
                        fila.getObject("categoria_id", UUID.class),
                        fila.getObject("categoria_superior_id", UUID.class),
                        fila.getString("nombre"),
                        fila.getBoolean("sancionado")))
                .list()
                .forEach(registro -> resultado.put(registro.id(), registro));
        return resultado;
    }

    /** Club y categoría de los equipos indicados. */
    Map<UUID, EquipoAlineacion> equipos(Collection<UUID> equipoIds) {
        if (equipoIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, EquipoAlineacion> resultado = new HashMap<>();
        jdbc.sql("""
                        SELECT e.id, e.club_id, siglim.categoria_de_equipo(e.id) AS categoria_id
                          FROM equipos e
                         WHERE e.id IN (:equipos)
                        """)
                .param("equipos", equipoIds)
                .query((fila, numero) -> new EquipoAlineacion(
                        fila.getObject("id", UUID.class),
                        fila.getObject("club_id", UUID.class),
                        fila.getObject("categoria_id", UUID.class)))
                .list()
                .forEach(equipo -> resultado.put(equipo.id(), equipo));
        return resultado;
    }

    /** Alineación actual de la cédula: registro → fila. */
    Map<UUID, UUID> alineacionActual(UUID cedulaId) {
        Map<UUID, UUID> resultado = new HashMap<>();
        jdbc.sql("SELECT id, registro_jugador_id FROM alineaciones WHERE cedula_id = :cedula")
                .param("cedula", cedulaId)
                .query((fila, numero) -> Map.entry(fila.getObject("registro_jugador_id", UUID.class),
                        fila.getObject("id", UUID.class)))
                .list()
                .forEach(par -> resultado.put(par.getKey(), par.getValue()));
        return resultado;
    }

    /** Filas de alineación que ya aparecen en algún evento de la cédula (gol, tarjeta, sustitución). */
    Set<UUID> conEventos(Collection<UUID> alineacionIds) {
        if (alineacionIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.sql("""
                        SELECT alineacion_id FROM eventos_cedula WHERE alineacion_id IN (:filas)
                        UNION
                        SELECT alineacion_entra_id FROM eventos_cedula WHERE alineacion_entra_id IN (:filas)
                        """)
                .param("filas", alineacionIds)
                .query(UUID.class)
                .list());
    }

    void eliminarAlineaciones(Collection<UUID> alineacionIds) {
        if (alineacionIds.isEmpty()) {
            return;
        }
        jdbc.sql("DELETE FROM alineaciones WHERE id IN (:filas)")
                .param("filas", alineacionIds)
                .update();
    }

    void actualizarAlineacion(UUID alineacionId, UUID equipoId, Integer numeroPlayera, boolean titular) {
        jdbc.sql("""
                        UPDATE alineaciones
                           SET equipo_id = :equipo, numero_playera = :playera, titular = :titular
                         WHERE id = :id
                        """)
                .param("id", alineacionId)
                .param("equipo", equipoId)
                .param("playera", numeroPlayera)
                .param("titular", titular)
                .update();
    }

    void insertarAlineacion(UUID cedulaId, UUID registroId, UUID equipoId, Integer numeroPlayera, boolean titular) {
        jdbc.sql("""
                        INSERT INTO alineaciones (cedula_id, registro_jugador_id, equipo_id, numero_playera, titular)
                        VALUES (:cedula, :registro, :equipo, :playera, :titular)
                        """)
                .param("cedula", cedulaId)
                .param("registro", registroId)
                .param("equipo", equipoId)
                .param("playera", numeroPlayera)
                .param("titular", titular)
                .update();
    }

    /**
     * Marcador por default de la versión vigente de los parámetros de la temporada (RF-126, DEC-24).
     * Vacío si la temporada no tiene parámetros.
     */
    Optional<MarcadorDefault> marcadorDefault(UUID temporadaId) {
        return jdbc.sql("""
                        SELECT p.goles_default_ganador, p.goles_default_perdedor, p.es_demo
                          FROM siglim.parametros_vigentes(:temporada) p
                         WHERE p.id IS NOT NULL
                        """)
                .param("temporada", temporadaId)
                .query((fila, numero) -> new MarcadorDefault(
                        fila.getInt("goles_default_ganador"),
                        fila.getInt("goles_default_perdedor"),
                        fila.getBoolean("es_demo")))
                .optional();
    }

    void guardarMarcador(UUID cedulaId, Integer golesLocal, Integer golesVisitante, Integer penalesLocal,
            Integer penalesVisitante, UUID noPresentadoEquipoId) {
        jdbc.sql("""
                        UPDATE cedulas
                           SET goles_local = :golesLocal, goles_visitante = :golesVisitante,
                               penales_local = :penalesLocal, penales_visitante = :penalesVisitante,
                               no_presentado_equipo_id = :noPresentado, actualizado_en = now()
                         WHERE id = :id
                        """)
                .param("id", cedulaId)
                .param("golesLocal", golesLocal)
                .param("golesVisitante", golesVisitante)
                .param("penalesLocal", penalesLocal)
                .param("penalesVisitante", penalesVisitante)
                .param("noPresentado", noPresentadoEquipoId)
                .update();
    }

    /** Marca el cambio de la alineación en la cédula para que {@code actualizadoEn} lo refleje. */
    void tocar(UUID cedulaId) {
        jdbc.sql("UPDATE cedulas SET actualizado_en = now() WHERE id = :id")
                .param("id", cedulaId)
                .update();
    }

    // ── Validación de la cédula (H-17.1) ──────────────────────────────────────────────────────

    /**
     * Personas de los árbitros con designación vigente en el partido, de cualquier función: el objetivo
     * de la cédula para el ámbito {@code PROPIO}, sin clubes ni jugadores (DEC-221).
     */
    List<UUID> personasArbitrosVigentes(UUID partidoId) {
        return jdbc.sql("""
                        SELECT DISTINCT a.persona_id
                          FROM designaciones d
                          JOIN arbitros a ON a.id = d.arbitro_id
                         WHERE d.partido_id = :partido AND d.vigente
                        """)
                .param("partido", partidoId)
                .query(UUID.class)
                .list();
    }

    /**
     * Si la persona del perfil es el árbitro central vigente del partido. Es la misma condición con la
     * que {@code tg_cedulas_validar} acepta la aprobación del árbitro (RF-123).
     */
    boolean esCentralVigente(UUID partidoId, UUID perfilId) {
        return jdbc.sql("SELECT " + ES_CENTRAL + " FROM partidos p WHERE p.id = :partido")
                .param("partido", partidoId)
                .param("perfil", perfilId)
                .query(Boolean.class)
                .optional()
                .orElse(false);
    }

    /**
     * Cédula de la liga bloqueada ({@code FOR UPDATE}) con lo que deciden la aprobación, la devolución y
     * la reapertura: estado, capturista, marcador y plazo. Se bloquea antes que el partido, igual que el
     * resto de la captura, para no cruzar bloqueos (DEC-226).
     */
    Optional<CedulaEnValidacion> bloquearParaValidar(UUID ligaId, UUID cedulaId) {
        return jdbc.sql("SELECT c.id, c.estado, c.partido_id, c.capturista_id, c.goles_local, c.goles_visitante,"
                        + " c.penales_local, c.penales_visitante, c.no_presentado_equipo_id, c.plazo_vence_en,"
                        + " c.plazo_vencido, " + PLAZO_VENCIDO + " AS plazo_vencido_efectivo"
                        + """
                           FROM cedulas c
                           JOIN partidos p ON p.id = c.partido_id
                           JOIN jornadas j ON j.id = p.jornada_id
                           JOIN grupos g ON g.id = j.grupo_id
                           JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                           JOIN temporadas t ON t.id = ct.temporada_id
                          WHERE c.id = :cedula AND t.liga_id = :liga
                            FOR UPDATE OF c
                         """)
                .param("cedula", cedulaId)
                .param("liga", ligaId)
                .query((fila, numero) -> new CedulaEnValidacion(
                        fila.getObject("id", UUID.class),
                        EstadoCedula.valueOf(fila.getString("estado")),
                        fila.getObject("partido_id", UUID.class),
                        fila.getObject("capturista_id", UUID.class),
                        fila.getObject("goles_local", Integer.class),
                        fila.getObject("goles_visitante", Integer.class),
                        fila.getObject("penales_local", Integer.class),
                        fila.getObject("penales_visitante", Integer.class),
                        fila.getObject("no_presentado_equipo_id", UUID.class),
                        enZonaDeNegocio(fila.getObject("plazo_vence_en", OffsetDateTime.class)),
                        fila.getBoolean("plazo_vencido"),
                        fila.getBoolean("plazo_vencido_efectivo")))
                .optional();
    }

    /**
     * Adelanta la marca de plazo vencido que pondría la tarea programada ({@link #marcarVencidas}, DEC-224), para que
     * {@code ck_cedulas_comision} y el trigger acepten la aprobación de la Comisión.
     */
    void marcarPlazoVencido(UUID cedulaId) {
        jdbc.sql("UPDATE cedulas SET plazo_vencido = true, actualizado_en = now() WHERE id = :id")
                .param("id", cedulaId)
                .update();
    }

    /**
     * {@code PENDIENTE_VALIDACION → APROBADA}. El trigger fija {@code aprobada_en} y repite VAL-021, RF-123 y
     * RF-124; el motivo del historial es el que el servicio fijó antes.
     */
    void aprobar(UUID cedulaId, UUID perfilId, boolean porComision) {
        jdbc.sql("""
                        UPDATE cedulas
                           SET estado = 'APROBADA', aprobada_por = :perfil, aprobada_por_comision = :comision,
                               actualizado_en = now()
                         WHERE id = :id
                        """)
                .param("id", cedulaId)
                .param("perfil", perfilId)
                .param("comision", porComision)
                .update();
    }

    /**
     * Marca {@code plazo_vencido} en las cédulas de la liga {@code PENDIENTE_VALIDACION}, sin marca y cuyo
     * plazo ya llegó ({@code plazo_vence_en <= :ahora}); la usa la tarea programada (DEC-227).
     *
     * <p>Un solo {@code UPDATE} condicional con {@code RETURNING}: solo las filas que cambiaron vuelven, así
     * que repetirla no devuelve nada. La condición se repite en el {@code WHERE} del {@code UPDATE} para que
     * una aprobación o una devolución concurrentes ganen: Postgres vuelve a evaluar la fila bloqueada y, si
     * ya no está pendiente o ya tiene la marca, la salta. El estado no cambia, así que
     * {@code tg_cedulas_historial} no escribe nada (DEC-229). El índice parcial {@code ix_cedulas_pendientes}
     * ({@code plazo_vence_en} con {@code WHERE estado = 'PENDIENTE_VALIDACION'}) cubre el estado y el rango
     * del plazo, así que cada ejecución solo lee las cédulas en espera cuyo plazo ya llegó; la marca y la
     * liga se filtran sobre esas pocas filas.
     *
     * @return las cédulas marcadas en esta ejecución
     */
    List<CedulaPlazoVencidoFila> marcarVencidas(UUID ligaId, OffsetDateTime ahora) {
        return jdbc.sql("""
                        WITH vencidas AS (
                            SELECT c.id
                              FROM cedulas c
                              JOIN partidos p ON p.id = c.partido_id
                              JOIN jornadas j ON j.id = p.jornada_id
                              JOIN grupos g ON g.id = j.grupo_id
                              JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                              JOIN temporadas t ON t.id = ct.temporada_id
                             WHERE t.liga_id = :liga
                               AND c.estado = 'PENDIENTE_VALIDACION'
                               AND NOT c.plazo_vencido
                               AND c.plazo_vence_en <= :ahora
                        )
                        UPDATE cedulas c
                           SET plazo_vencido = true, actualizado_en = now()
                          FROM vencidas v
                         WHERE c.id = v.id AND c.estado = 'PENDIENTE_VALIDACION' AND NOT c.plazo_vencido
                        RETURNING c.id, c.partido_id, c.plazo_vence_en
                        """)
                .param("liga", ligaId)
                .param("ahora", ahora, Types.TIMESTAMP_WITH_TIMEZONE)
                .query((fila, numero) -> new CedulaPlazoVencidoFila(
                        fila.getObject("id", UUID.class),
                        fila.getObject("partido_id", UUID.class),
                        fila.getObject("plazo_vence_en", OffsetDateTime.class)))
                .list();
    }

    /** Cédula que la tarea del plazo marcó como vencida (DEC-227). */
    record CedulaPlazoVencidoFila(UUID id, UUID partidoId, OffsetDateTime plazoVenceEn) {
    }

    /**
     * {@code PENDIENTE_VALIDACION → DEVUELTA} con las observaciones del árbitro. Sin motivo fijado, el
     * trigger del historial guarda esas observaciones como motivo (DEC-225). Limpia {@code plazo_vencido}:
     * la marca es de la ronda de validación (DEC-228).
     */
    void devolver(UUID cedulaId, String observaciones) {
        // El plazo es de la ronda de validación: sin esto, una cédula devuelta después de marcada saldría
        // como vencida en la bandeja (plazo_vencido OR ...), contra DEC-224.
        jdbc.sql("""
                        UPDATE cedulas
                           SET estado = 'DEVUELTA', devuelta_observaciones = :observaciones, plazo_vencido = false,
                               actualizado_en = now()
                         WHERE id = :id
                        """)
                .param("id", cedulaId)
                .param("observaciones", observaciones)
                .update();
    }

    /** {@code DEVUELTA → EN_CAPTURA}; {@code capturista_id} no cambia (DEC-225). */
    void reabrir(UUID cedulaId) {
        jdbc.sql("UPDATE cedulas SET estado = 'EN_CAPTURA', actualizado_en = now() WHERE id = :id")
                .param("id", cedulaId)
                .update();
    }

    /**
     * {@code EN_CURSO → FINALIZADO} al aprobarse la cédula (RF-127). Solo cambia {@code estado}, así que no
     * corre {@code tg_partidos_programacion}; {@code tg_partidos_estado} exige la cédula aprobada y el
     * motivo que el servicio fijó antes.
     */
    void finalizarPartido(UUID partidoId) {
        jdbc.sql("UPDATE partidos SET estado = 'FINALIZADO', actualizado_en = now() WHERE id = :id")
                .param("id", partidoId)
                .update();
    }

    /**
     * Resultado oficial por cédula (RF-048, VAL-009). Es el <b>único</b> {@code INSERT} en {@code resultados}
     * del backend: solo lo llama la aprobación de la cédula, en su transacción (DEC-226, criterio 5 de
     * H-17). {@code tg_resultados_version} exige la cédula aprobada, numera la versión y deja vigente esta.
     *
     * @return el identificador del resultado creado
     */
    UUID insertarResultadoDeCedula(UUID partidoId, UUID cedulaId, int golesLocal, int golesVisitante,
            Integer penalesLocal, Integer penalesVisitante, boolean porDefault, String motivo, UUID perfilId) {
        return jdbc.sql("""
                        INSERT INTO resultados (partido_id, goles_local, goles_visitante, penales_local, penales_visitante,
                                                origen, cedula_id, por_default, motivo, registrado_por)
                        VALUES (:partido, :golesLocal, :golesVisitante, :penalesLocal, :penalesVisitante,
                                'CEDULA', :cedula, :porDefault, :motivo, :perfil)
                        RETURNING id
                        """)
                .param("partido", partidoId)
                .param("golesLocal", golesLocal)
                .param("golesVisitante", golesVisitante)
                .param("penalesLocal", penalesLocal)
                .param("penalesVisitante", penalesVisitante)
                .param("cedula", cedulaId)
                .param("porDefault", porDefault)
                .param("motivo", motivo)
                .param("perfil", perfilId)
                .query(UUID.class)
                .single();
    }

    // ── Bandeja (DEC-222) ─────────────────────────────────────────────────────────────────────

    private static final String DESDE_BANDEJA = """
              FROM cedulas c
              JOIN partidos p ON p.id = c.partido_id
              JOIN jornadas j ON j.id = p.jornada_id
              JOIN grupos g ON g.id = j.grupo_id
              JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
              JOIN categorias cat ON cat.id = ct.categoria_id
              JOIN temporadas t ON t.id = ct.temporada_id
              JOIN equipos el ON el.id = p.equipo_local_id
              JOIN equipos ev ON ev.id = p.equipo_visitante_id
              JOIN canchas ca ON ca.id = p.cancha_id
              LEFT JOIN perfiles cap ON cap.id = c.capturista_id
            """;

    /**
     * Visibilidad de la bandeja (DEC-222): {@code LIGA} ve todas las cédulas de la liga; {@code PROPIO},
     * las de los partidos donde la sesión (o el menor bajo su tutela) es el árbitro central vigente. El
     * ámbito de club no ve ninguna: el objetivo de la cédula no lleva clubes (DEC-221).
     */
    private static final String VISIBLE_BANDEJA = """
             t.liga_id = :liga
             AND (:todaLaLiga
                  OR (:propio AND EXISTS (SELECT 1 FROM designaciones d JOIN arbitros a ON a.id = d.arbitro_id
                                           WHERE d.partido_id = p.id AND d.vigente AND d.funcion = 'CENTRAL'
                                             AND siglim.es_titular(a.persona_id))))
             AND (CAST(:estadoFiltro AS text) IS NULL OR c.estado = CAST(:estadoFiltro AS siglim.estado_cedula))
             AND (CAST(:plazoVencido AS boolean) IS NULL OR\s""" + PLAZO_VENCIDO + " = :plazoVencido)\n";

    /**
     * Página de la bandeja en una sola consulta, sin N+1: partido, marcador, plazo, capturista y si la
     * sesión es el central vigente (para las acciones). Orden: fin del plazo ascendente (sin plazo al
     * final) y luego {@code id}.
     */
    List<FilaBandeja> listarBandeja(UUID ligaId, FiltroCedulas filtro, AlcanceAutorizacion alcance, UUID perfilId) {
        return conFiltrosBandeja(jdbc.sql("""
                        SELECT c.id, c.estado, c.capturista_id, cap.nombre_mostrado AS capturista_nombre,
                               c.goles_local, c.goles_visitante, c.penales_local, c.penales_visitante,
                               c.no_presentado_equipo_id IS NOT NULL AS por_default, c.enviada_en, c.plazo_vence_en,
                        """ + PLAZO_VENCIDO + " AS plazo_vencido_efectivo, " + ES_CENTRAL + " AS es_central," + """
                               p.id AS partido_id, p.inicio, p.estado AS partido_estado,
                               ca.id AS cancha_id, ca.nombre AS cancha_nombre,
                               cat.id AS categoria_id, cat.nombre AS categoria_nombre,
                               g.id AS grupo_id, g.nombre AS grupo_nombre,
                               j.id AS jornada_id, j.numero AS jornada_numero,
                               el.id AS local_id, el.nombre AS local_nombre,
                               ev.id AS visitante_id, ev.nombre AS visitante_nombre
                        """ + DESDE_BANDEJA + " WHERE " + VISIBLE_BANDEJA
                        + " ORDER BY c.plazo_vence_en ASC NULLS LAST, c.id LIMIT :limite OFFSET :desplazamiento"),
                ligaId, filtro, alcance)
                .param("perfil", perfilId)
                .param("limite", filtro.tamano())
                .param("desplazamiento", (long) filtro.pagina() * filtro.tamano())
                .query(CedulaRepository::aFilaBandeja)
                .list();
    }

    /** Total de la bandeja con la misma condición que la página. */
    long contarBandeja(UUID ligaId, FiltroCedulas filtro, AlcanceAutorizacion alcance) {
        return conFiltrosBandeja(jdbc.sql("SELECT count(*)" + DESDE_BANDEJA + " WHERE " + VISIBLE_BANDEJA),
                ligaId, filtro, alcance)
                .query(Long.class)
                .single();
    }

    private static StatementSpec conFiltrosBandeja(StatementSpec sentencia, UUID ligaId, FiltroCedulas filtro,
            AlcanceAutorizacion alcance) {
        return sentencia
                .param("liga", ligaId)
                .param("todaLaLiga", alcance.todaLaLiga())
                .param("propio", alcance.propio())
                .param("estadoFiltro", filtro.estado() == null ? null : filtro.estado().name(), Types.VARCHAR)
                .param("plazoVencido", filtro.plazoVencido(), Types.BOOLEAN);
    }

    private static FilaBandeja aFilaBandeja(ResultSet fila, int numero) throws SQLException {
        String capturistaNombre = fila.getString("capturista_nombre");
        return new FilaBandeja(
                fila.getObject("id", UUID.class),
                EstadoCedula.valueOf(fila.getString("estado")),
                new CedulaBandejaDto.PartidoResumen(
                        fila.getObject("partido_id", UUID.class),
                        enZonaDeNegocio(fila.getObject("inicio", OffsetDateTime.class)),
                        EstadoPartido.valueOf(fila.getString("partido_estado")),
                        referencia(fila, "cancha"),
                        referencia(fila, "categoria"),
                        referencia(fila, "grupo"),
                        new CedulaBandejaDto.Jornada(fila.getObject("jornada_id", UUID.class),
                                fila.getInt("jornada_numero")),
                        referencia(fila, "local"),
                        referencia(fila, "visitante")),
                new CedulaBandejaDto.Marcador(
                        fila.getObject("goles_local", Integer.class),
                        fila.getObject("goles_visitante", Integer.class),
                        fila.getObject("penales_local", Integer.class),
                        fila.getObject("penales_visitante", Integer.class),
                        fila.getBoolean("por_default")),
                enZonaDeNegocio(fila.getObject("enviada_en", OffsetDateTime.class)),
                enZonaDeNegocio(fila.getObject("plazo_vence_en", OffsetDateTime.class)),
                fila.getBoolean("plazo_vencido_efectivo"),
                new ReferenciaDto(fila.getObject("capturista_id", UUID.class), capturistaNombre),
                fila.getBoolean("es_central"));
    }

    private static ReferenciaDto referencia(ResultSet fila, String prefijo) throws SQLException {
        return new ReferenciaDto(fila.getObject(prefijo + "_id", UUID.class), fila.getString(prefijo + "_nombre"));
    }

    private static CedulaDto aCedula(ResultSet fila) throws SQLException {
        UUID noPresentadoId = fila.getObject("no_presentado_id", UUID.class);
        boolean porDefault = noPresentadoId != null;
        MarcadorDto marcador = new MarcadorDto(
                fila.getObject("goles_local", Integer.class),
                fila.getObject("goles_visitante", Integer.class),
                fila.getObject("penales_local", Integer.class),
                fila.getObject("penales_visitante", Integer.class),
                porDefault ? new ReferenciaDto(noPresentadoId, fila.getString("no_presentado_nombre")) : null,
                porDefault,
                porDefault && fila.getBoolean("parametros_demo"));
        UUID capturistaId = fila.getObject("capturista_id", UUID.class);
        UUID aprobadaPor = fila.getObject("aprobada_por", UUID.class);
        return new CedulaDto(
                fila.getObject("id", UUID.class),
                new PartidoDto(
                        fila.getObject("partido_id", UUID.class),
                        new ReferenciaDto(fila.getObject("local_id", UUID.class), fila.getString("local_nombre")),
                        new ReferenciaDto(fila.getObject("visitante_id", UUID.class),
                                fila.getString("visitante_nombre")),
                        enZonaDeNegocio(fila.getObject("inicio", OffsetDateTime.class)),
                        EstadoPartido.valueOf(fila.getString("partido_estado"))),
                EstadoCedula.valueOf(fila.getString("estado")),
                capturistaId == null ? null : new ReferenciaDto(capturistaId, fila.getString("capturista_nombre")),
                marcador,
                List.of(),
                List.of(),
                List.of(),
                fila.getString("observaciones"),
                enZonaDeNegocio(fila.getObject("enviada_en", OffsetDateTime.class)),
                enZonaDeNegocio(fila.getObject("plazo_vence_en", OffsetDateTime.class)),
                fila.getString("devuelta_observaciones"),
                fila.getBoolean("plazo_vencido_efectivo"),
                aprobadaPor == null ? null : new ReferenciaDto(aprobadaPor, fila.getString("aprobada_por_nombre")),
                enZonaDeNegocio(fila.getObject("aprobada_en", OffsetDateTime.class)),
                fila.getBoolean("aprobada_por_comision"),
                enZonaDeNegocio(fila.getObject("creado_en", OffsetDateTime.class)),
                enZonaDeNegocio(fila.getObject("actualizado_en", OffsetDateTime.class)));
    }

    private static OffsetDateTime enZonaDeNegocio(OffsetDateTime instante) {
        return instante == null ? null : instante.atZoneSameInstant(ZONA_DE_NEGOCIO).toOffsetDateTime();
    }

    /** Partido bloqueado para abrir su cédula. */
    record PartidoCedula(UUID id, EstadoPartido estado, UUID equipoLocalId, UUID equipoVisitanteId,
                         UUID temporadaId) {
    }

    /** Cédula bloqueada con lo necesario para validar la captura. */
    record CedulaBloqueada(UUID id, EstadoCedula estado, UUID partidoId, UUID equipoLocalId,
                           UUID equipoVisitanteId, UUID temporadaId) {

        boolean juega(UUID equipoId) {
            return equipoLocalId.equals(equipoId) || equipoVisitanteId.equals(equipoId);
        }
    }

    /** Registro de jugador con lo que decide su elegibilidad. */
    record RegistroAlineable(UUID id, String estado, UUID temporadaId, UUID equipoId, UUID clubId,
                             UUID categoriaId, UUID categoriaSuperiorId, String nombre, boolean sancionado) {
    }

    /** Club y categoría de un equipo. */
    record EquipoAlineacion(UUID id, UUID clubId, UUID categoriaId) {
    }

    /** Goles del marcador por default y si son valores de demostración. */
    record MarcadorDefault(int golesGanador, int golesPerdedor, boolean esDemo) {
    }

    /** Registro que se puede proponer para la alineación, con el equipo del partido con el que jugaría. */
    record Candidato(UUID registroId, UUID equipoPartidoId, ReferenciaDto equipoRegistro) {
    }

    /**
     * Cédula bloqueada con lo que deciden la aprobación, la devolución y la reapertura (H-17.1).
     *
     * @param plazoVencido         la marca guardada en la fila
     * @param plazoVencidoEfectivo la marca o el plazo ya pasado (DEC-224)
     */
    record CedulaEnValidacion(UUID id, EstadoCedula estado, UUID partidoId, UUID capturistaId, Integer golesLocal,
                              Integer golesVisitante, Integer penalesLocal, Integer penalesVisitante,
                              UUID noPresentadoEquipoId, OffsetDateTime plazoVenceEn, boolean plazoVencido,
                              boolean plazoVencidoEfectivo) {
    }

    /** Fila de la bandeja antes de calcular las acciones; {@code esCentral} si la sesión es el central vigente. */
    record FilaBandeja(UUID id, EstadoCedula estado, CedulaBandejaDto.PartidoResumen partido,
                       CedulaBandejaDto.Marcador marcador, OffsetDateTime enviadaEn, OffsetDateTime plazoVenceEn,
                       boolean plazoVencido, ReferenciaDto capturista, boolean esCentral) {
    }

    /** Estado de la captura que decide si la cédula se puede enviar (VAL-020). */
    record DatosEnvio(boolean conMarcador, UUID noPresentadoEquipoId, String localNombre, String visitanteNombre,
                      long jugadoresLocal, long jugadoresVisitante) {
    }
}

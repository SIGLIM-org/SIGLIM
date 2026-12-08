package mx.tecnm.morelia.siglim.disciplina;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.FolioDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Acceso a {@code recursos} y a lo que su interposición y resolución leen del expediente (RF-067). Las
 * transiciones del expediente ({@code RESUELTO → EN_RECURSO → CERRADO}) las hace el trigger
 * {@code tg_recursos_expediente} al insertar o resolver el recurso: la Directiva no puede actualizar
 * expedientes (RLS).
 *
 * <p>Refs: B-21.1, RF-067, ADR-0002
 */
@Repository
class RecursosRepository {

    private static final String SELECCION_RECURSO = """
            SELECT r.id, r.expediente_id, x.folio, x.temporada_id, r.resolucion_id, rs.resuelta_en,
                   r.club_id, c.nombre AS club_nombre, r.motivo, r.estado::text AS estado, r.interpuesto_en,
                   r.resolucion_final_id
              FROM recursos r
              JOIN expedientes x ON x.id = r.expediente_id
              JOIN resoluciones rs ON rs.id = r.resolucion_id
              JOIN clubes c ON c.id = r.club_id
            """;

    private final JdbcClient jdbc;

    RecursosRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Expediente de la liga visible para la sesión (RLS), sin candado: el trigger toma el suyo. */
    Optional<ExpedienteRecurrible> buscarExpediente(UUID ligaId, UUID id) {
        return jdbc.sql("""
                        SELECT id, folio, estado::text AS estado, temporada_id
                          FROM expedientes WHERE id = :id AND liga_id = :liga
                        """)
                .param("id", id)
                .param("liga", ligaId)
                .query((fila, numero) -> new ExpedienteRecurrible(
                        fila.getObject("id", UUID.class),
                        fila.getString("folio"),
                        EstadoExpediente.valueOf(fila.getString("estado")),
                        fila.getObject("temporada_id", UUID.class)))
                .optional();
    }

    /** La resolución de primera instancia más reciente del expediente: la que se impugna. */
    Optional<ResolucionImpugnada> resolucionImpugnable(UUID expedienteId) {
        return jdbc.sql("""
                        SELECT id, articulo_id, sin_sancion, resuelta_en
                          FROM resoluciones
                         WHERE expediente_id = :expediente AND instancia = 'PRIMERA'
                         ORDER BY resuelta_en DESC, id DESC
                         LIMIT 1
                        """)
                .param("expediente", expedienteId)
                .query((fila, numero) -> new ResolucionImpugnada(
                        fila.getObject("id", UUID.class),
                        fila.getObject("articulo_id", UUID.class),
                        fila.getBoolean("sin_sancion"),
                        fila.getObject("resuelta_en", OffsetDateTime.class)))
                .optional();
    }

    /** Días hábiles del plazo en la versión vigente de los parámetros de la temporada (RF-067, PEN-041). */
    Optional<ParametroPlazo> parametroPlazo(UUID temporadaId) {
        return jdbc.sql("""
                        SELECT plazo_recurso_dias_habiles, es_demo
                          FROM parametros_temporada
                         WHERE temporada_id = :temporada
                         ORDER BY version DESC
                         LIMIT 1
                        """)
                .param("temporada", temporadaId)
                .query((fila, numero) -> new ParametroPlazo(fila.getInt("plazo_recurso_dias_habiles"),
                        fila.getBoolean("es_demo")))
                .optional();
    }

    /** Interpone el recurso; el trigger pasa el expediente a {@code EN_RECURSO}. */
    UUID insertar(UUID expedienteId, UUID resolucionId, UUID clubId, String motivo, UUID perfilId) {
        return jdbc.sql("""
                        INSERT INTO recursos (expediente_id, resolucion_id, club_id, motivo, interpuesto_por)
                        VALUES (:expediente, :resolucion, :club, :motivo, :perfil)
                        RETURNING id
                        """)
                .param("expediente", expedienteId)
                .param("resolucion", resolucionId)
                .param("club", clubId)
                .param("motivo", motivo)
                .param("perfil", perfilId)
                .query(UUID.class)
                .single();
    }

    /** Lee el recurso de la liga y toma su candado hasta el fin de la transacción. */
    Optional<RecursoBloqueado> bloquear(UUID ligaId, UUID id) {
        return jdbc.sql("""
                        SELECT r.id, r.expediente_id, x.folio, r.resolucion_id, rs.articulo_id, rs.sin_sancion,
                               r.club_id, r.estado::text AS estado
                          FROM recursos r
                          JOIN expedientes x ON x.id = r.expediente_id
                          JOIN resoluciones rs ON rs.id = r.resolucion_id
                         WHERE r.id = :id AND x.liga_id = :liga
                           FOR UPDATE OF r
                        """)
                .param("id", id)
                .param("liga", ligaId)
                .query((fila, numero) -> new RecursoBloqueado(
                        fila.getObject("id", UUID.class),
                        fila.getObject("expediente_id", UUID.class),
                        fila.getString("folio"),
                        fila.getObject("resolucion_id", UUID.class),
                        fila.getObject("articulo_id", UUID.class),
                        fila.getBoolean("sin_sancion"),
                        fila.getObject("club_id", UUID.class),
                        EstadoRecurso.valueOf(fila.getString("estado"))))
                .optional();
    }

    /** Resolución del Presidente en instancia de recurso; inmutable por {@code tg_resoluciones_inmutable}. */
    UUID insertarResolucionDeRecurso(UUID expedienteId, UUID articuloId, String fundamentos, boolean sinSancion,
            UUID perfilId) {
        return jdbc.sql("""
                        INSERT INTO resoluciones (expediente_id, instancia, articulo_id, fundamentos, sin_sancion,
                                                  resuelta_por)
                        VALUES (:expediente, 'RECURSO', :articulo, :fundamentos, :sinSancion, :perfil)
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

    /** Marca el recurso resuelto; el trigger cierra el expediente. */
    void marcarResuelto(UUID id, UUID resolucionFinalId) {
        jdbc.sql("UPDATE recursos SET estado = 'RESUELTO', resolucion_final_id = :resolucion WHERE id = :id")
                .param("resolucion", resolucionFinalId)
                .param("id", id)
                .update();
    }

    /** Recurso con su expediente, club y la fecha de la resolución impugnada. */
    Optional<FilaRecurso> buscar(UUID ligaId, UUID id) {
        return jdbc.sql(SELECCION_RECURSO + " WHERE r.id = :id AND x.liga_id = :liga")
                .param("id", id)
                .param("liga", ligaId)
                .query((fila, numero) -> new FilaRecurso(
                        fila.getObject("id", UUID.class),
                        new FolioDto(fila.getObject("expediente_id", UUID.class), fila.getString("folio")),
                        fila.getObject("temporada_id", UUID.class),
                        fila.getObject("resolucion_id", UUID.class),
                        fila.getObject("resuelta_en", OffsetDateTime.class),
                        new ReferenciaDto(fila.getObject("club_id", UUID.class), fila.getString("club_nombre")),
                        fila.getString("motivo"),
                        EstadoRecurso.valueOf(fila.getString("estado")),
                        fila.getObject("interpuesto_en", OffsetDateTime.class),
                        fila.getObject("resolucion_final_id", UUID.class)))
                .optional();
    }

    /** Expediente que se quiere recurrir. */
    record ExpedienteRecurrible(UUID id, String folio, EstadoExpediente estado, UUID temporadaId) {
    }

    /** Resolución de primera instancia que se impugna. */
    record ResolucionImpugnada(UUID id, UUID articuloId, boolean sinSancion, OffsetDateTime resueltaEn) {
    }

    /** Plazo de la versión vigente de parámetros y si es de demostración. */
    record ParametroPlazo(int diasHabiles, boolean esDemo) {
    }

    /**
     * Recurso bloqueado para resolverlo, con el artículo y la marca «sin sanción» de la resolución impugnada.
     */
    record RecursoBloqueado(UUID id, UUID expedienteId, String folio, UUID resolucionId, UUID articuloId,
                            boolean sinSancion, UUID clubId, EstadoRecurso estado) {
    }

    /** Recurso leído para responder. */
    record FilaRecurso(UUID id, FolioDto expediente, UUID temporadaId, UUID resolucionId,
                       OffsetDateTime resolucionImpugnadaEn, ReferenciaDto club, String motivo, EstadoRecurso estado,
                       OffsetDateTime interpuestoEn, UUID resolucionFinalId) {
    }
}

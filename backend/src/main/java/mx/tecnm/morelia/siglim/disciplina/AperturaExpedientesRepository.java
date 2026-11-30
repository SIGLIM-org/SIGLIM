package mx.tecnm.morelia.siglim.disciplina;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL de la apertura automática de expedientes por incidencia (H-27.1, RF-057, RF-058).
 *
 * <p>Corre en la transacción de quien aprueba la cédula, que puede ser el árbitro central (ámbito
 * {@code PROPIO}): por RLS ese perfil no ve los expedientes de la liga. Por eso aquí no hay
 * {@code RETURNING}, {@code ON CONFLICT} ni lecturas de {@code expedientes} (las tres aplican la política
 * de lectura): el identificador lo genera el servicio y el consecutivo del folio lo da
 * {@code siguiente_consecutivo_expediente}.
 *
 * <p>Refs: H-27.1, RF-057, RF-058, RN-046, ADR-0014
 */
@Repository
class AperturaExpedientesRepository {

    private final JdbcClient jdbc;

    AperturaExpedientesRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Incidencias de la cédula cuyo tipo abre expediente (RN-046), con la temporada del partido y cuántos
     * involucrados tienen. Se considera la marca del tipo aunque después se haya desactivado: la incidencia
     * se registró con él (RN-005). Orden: minuto (sin minuto al final) y luego el identificador.
     */
    List<IncidenciaQueAbre> incidenciasQueAbren(UUID ligaId, UUID cedulaId) {
        return jdbc.sql("""
                        SELECT i.id AS incidencia_id, i.descripcion, t.codigo AS tipo_codigo,
                               tm.id AS temporada_id, CAST(extract(year FROM tm.fecha_inicio) AS integer) AS anio,
                               (SELECT count(*) FROM incidencia_involucrados v WHERE v.incidencia_id = i.id) AS involucrados
                          FROM incidencias i
                          JOIN tipos_incidencia t ON t.id = i.tipo_incidencia_id
                          JOIN cedulas c ON c.id = i.cedula_id
                          JOIN partidos p ON p.id = c.partido_id
                          JOIN jornadas j ON j.id = p.jornada_id
                          JOIN grupos g ON g.id = j.grupo_id
                          JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                          JOIN temporadas tm ON tm.id = ct.temporada_id
                         WHERE i.cedula_id = :cedula
                           AND t.liga_id = :liga
                           AND tm.liga_id = :liga
                           AND t.abre_expediente
                         ORDER BY i.minuto NULLS LAST, i.id
                        """)
                .param("cedula", cedulaId)
                .param("liga", ligaId)
                .query(IncidenciaQueAbre.class)
                .list();
    }

    /** Siguiente consecutivo de los folios de la liga con ese prefijo; serializa hasta el fin de la transacción. */
    int siguienteConsecutivo(UUID ligaId, String prefijo) {
        return jdbc.sql("SELECT siglim.siguiente_consecutivo_expediente(:liga, :prefijo)")
                .param("liga", ligaId)
                .param("prefijo", prefijo)
                .query(Integer.class)
                .single();
    }

    /** Abre el expediente {@code ABIERTO} con origen {@code INCIDENCIA}; el trigger escribe su historial. */
    void insertar(UUID id, UUID ligaId, UUID temporadaId, String folio, UUID incidenciaId, String descripcion,
            UUID abiertoPor) {
        jdbc.sql("""
                        INSERT INTO expedientes (id, liga_id, temporada_id, folio, origen, incidencia_id, estado,
                                                 descripcion, abierto_por)
                        VALUES (:id, :liga, :temporada, :folio, 'INCIDENCIA', :incidencia, 'ABIERTO', :descripcion,
                                :abiertoPor)
                        """)
                .param("id", id)
                .param("liga", ligaId)
                .param("temporada", temporadaId)
                .param("folio", folio)
                .param("incidencia", incidenciaId)
                .param("descripcion", descripcion)
                .param("abiertoPor", abiertoPor)
                .update();
    }

    /** Incidencia de la cédula que abre expediente, con lo que necesita su apertura. */
    record IncidenciaQueAbre(UUID incidenciaId, String descripcion, String tipoCodigo, UUID temporadaId, int anio,
                             long involucrados) {
    }
}

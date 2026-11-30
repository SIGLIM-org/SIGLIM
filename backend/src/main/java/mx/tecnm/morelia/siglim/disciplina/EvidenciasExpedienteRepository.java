package mx.tecnm.morelia.siglim.disciplina;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.ArchivoAlmacenado;
import mx.tecnm.morelia.siglim.disciplina.EvidenciaDto.PerfilDto;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL de las evidencias de un expediente: filas de {@code documentos} con {@code expediente_id} y el
 * tipo {@code EVIDENCIA} del catálogo {@code tipos_documento}. El expediente se lee aquí solo para
 * validar su estado; su ciclo de vida es de H-27.
 *
 * <p>Todo corre dentro de la transacción del servicio, sujeto a RLS ({@code expedientes_leer},
 * {@code documentos_leer}): un expediente o una evidencia que el usuario no ve no existe para él.
 *
 * <p><b>Concurrencia.</b> La carga bloquea el expediente con {@code FOR UPDATE OF x} para que no se
 * resuelva ni se cierre mientras se agrega la evidencia.
 *
 * <p>Refs: B-18.1, RF-059, ADR-0013
 */
@Repository
class EvidenciasExpedienteRepository {

    static final String TIPO_EVIDENCIA = "EVIDENCIA";

    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    private static final String EXPEDIENTE = """
            SELECT x.id, x.folio, x.estado, t.estado AS temporada_estado
              FROM expedientes x
              JOIN temporadas t ON t.id = x.temporada_id
             WHERE x.id = :id AND x.liga_id = :ligaId
            """;

    private static final String EVIDENCIA = """
            SELECT d.id, d.expediente_id, d.tipo_mime, d.tamano_bytes, d.cargado_por,
                   pf.nombre_mostrado AS cargado_por_nombre, d.cargado_en, d.s3_bucket, d.s3_clave
              FROM documentos d
              JOIN expedientes x ON x.id = d.expediente_id
              LEFT JOIN perfiles pf ON pf.id = d.cargado_por
            """;

    private final JdbcClient jdbc;

    EvidenciasExpedienteRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** El expediente de la liga con su estado y el de su temporada; vacío si no existe o no se ve. */
    Optional<ExpedienteDeEvidencias> buscarExpediente(UUID ligaId, UUID expedienteId) {
        return jdbc.sql(EXPEDIENTE)
                .param("id", expedienteId)
                .param("ligaId", ligaId)
                .query(EvidenciasExpedienteRepository::expediente)
                .optional();
    }

    /** Como {@link #buscarExpediente}, pero bloquea la fila del expediente hasta el fin de la transacción. */
    Optional<ExpedienteDeEvidencias> bloquearExpediente(UUID ligaId, UUID expedienteId) {
        return jdbc.sql(EXPEDIENTE + " FOR UPDATE OF x")
                .param("id", expedienteId)
                .param("ligaId", ligaId)
                .query(EvidenciasExpedienteRepository::expediente)
                .optional();
    }

    /** Identificador del tipo {@code EVIDENCIA} del catálogo semilla. */
    long tipoEvidencia() {
        return jdbc.sql("SELECT id FROM tipos_documento WHERE codigo = :codigo")
                .param("codigo", TIPO_EVIDENCIA)
                .query(Long.class)
                .optional()
                .orElseThrow(() -> new IllegalStateException("Falta el tipo de documento " + TIPO_EVIDENCIA));
    }

    void insertar(UUID documentoId, long tipoDocumentoId, UUID expedienteId, ArchivoAlmacenado archivo,
            UUID cargadoPor) {
        jdbc.sql("""
                        INSERT INTO documentos (id, tipo_documento_id, expediente_id, s3_bucket, s3_clave, url, tipo_mime,
                                                tamano_bytes, sha256, cargado_por)
                        VALUES (:id, :tipo, :expediente, :s3Bucket, :s3Clave, :url, :tipoMime, :tamanoBytes, :sha256,
                                :cargadoPor)
                        """)
                .param("id", documentoId)
                .param("tipo", tipoDocumentoId)
                .param("expediente", expedienteId)
                .param("s3Bucket", archivo.s3Bucket())
                .param("s3Clave", archivo.s3Clave())
                .param("url", archivo.url())
                .param("tipoMime", archivo.tipoMime())
                .param("tamanoBytes", archivo.tamanoBytes())
                .param("sha256", archivo.sha256())
                .param("cargadoPor", cargadoPor)
                .update();
    }

    /** Las evidencias del expediente, de la más antigua a la más reciente. */
    List<EvidenciaAlmacenada> listar(UUID ligaId, UUID expedienteId) {
        return jdbc.sql(EVIDENCIA + """
                         WHERE d.expediente_id = :expediente AND x.liga_id = :ligaId
                         ORDER BY d.cargado_en, d.id
                        """)
                .param("expediente", expedienteId)
                .param("ligaId", ligaId)
                .query(EvidenciasExpedienteRepository::evidencia)
                .list();
    }

    /** Una evidencia de ese expediente; vacío si no existe, es de otro dueño o no se ve. */
    Optional<EvidenciaAlmacenada> buscarEvidencia(UUID ligaId, UUID expedienteId, UUID evidenciaId) {
        return jdbc.sql(EVIDENCIA + " WHERE d.id = :id AND d.expediente_id = :expediente AND x.liga_id = :ligaId")
                .param("id", evidenciaId)
                .param("expediente", expedienteId)
                .param("ligaId", ligaId)
                .query(EvidenciasExpedienteRepository::evidencia)
                .optional();
    }

    private static ExpedienteDeEvidencias expediente(ResultSet fila, int numero) throws SQLException {
        return new ExpedienteDeEvidencias(
                fila.getObject("id", UUID.class),
                fila.getString("folio"),
                EstadoExpediente.valueOf(fila.getString("estado")),
                EstadoTemporada.valueOf(fila.getString("temporada_estado")));
    }

    private static EvidenciaAlmacenada evidencia(ResultSet fila, int numero) throws SQLException {
        OffsetDateTime cargadoEn = fila.getObject("cargado_en", OffsetDateTime.class);
        UUID cargadoPor = fila.getObject("cargado_por", UUID.class);
        EvidenciaDto dto = new EvidenciaDto(
                fila.getObject("id", UUID.class),
                fila.getObject("expediente_id", UUID.class),
                fila.getString("tipo_mime"),
                fila.getInt("tamano_bytes"),
                new PerfilDto(cargadoPor, fila.getString("cargado_por_nombre")),
                cargadoEn.atZoneSameInstant(ZONA_DE_NEGOCIO).toOffsetDateTime());
        return new EvidenciaAlmacenada(dto, fila.getString("s3_bucket"), fila.getString("s3_clave"));
    }

    /** Lo que el servicio necesita del expediente para aceptar evidencias. */
    record ExpedienteDeEvidencias(UUID id, String folio, EstadoExpediente estado, EstadoTemporada temporadaEstado) {
    }

    /** La evidencia con la ubicación en S3, que nunca sale en la respuesta. */
    record EvidenciaAlmacenada(EvidenciaDto dto, String s3Bucket, String s3Clave) {
    }
}

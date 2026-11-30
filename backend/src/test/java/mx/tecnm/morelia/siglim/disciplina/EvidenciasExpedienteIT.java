package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.AlmacenamientoEnMemoriaPrueba;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.AlmacenamientoEnMemoriaPrueba.AlmacenamientoEnMemoria;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.EnlaceTemporal;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ArchivoRechazadoException;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * B-18.1 contra PostgreSQL con RLS: la Comisión Disciplinaria adjunta evidencias a un expediente
 * (RF-059), con tipo por firma (415), enlace prefirmado de 60 s, auditoría sin URL ni datos de S3 y
 * ámbito de liga.
 */
class EvidenciasExpedienteIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F'};
    private static final byte[] PDF = "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\n%%EOF\n"
            .getBytes(StandardCharsets.US_ASCII);

    @Autowired
    private EvidenciasExpedienteService evidencias;

    @Autowired
    private AlmacenamientoEnMemoria almacenamiento;

    @Test
    @DisplayName("RF-059 · RNF-018: la Comisión carga evidencias, las lista y abre un enlace de 60 s; todo se audita sin URL")
    void flujoCompleto() {
        UUID temporada = temporada();
        UUID expediente = expediente(temporada, "ABIERTO");
        UUID comision = perfilDeLiga("COMISION_DISCIPLINARIA");

        iniciarSesion(comision);
        EvidenciaDto foto = evidencias.cargar(expediente, JPEG);
        EvidenciaDto acta = evidencias.cargar(expediente, PDF);

        assertThat(foto.expedienteId()).isEqualTo(expediente);
        assertThat(foto.tipoMime()).isEqualTo("image/jpeg");
        assertThat(acta.tipoMime()).isEqualTo("application/pdf");
        assertThat(foto.cargadoPor().id()).isEqualTo(comision);
        Map<String, Object> fila = jdbc.sql("""
                        SELECT td.codigo, d.s3_clave, d.sha256, d.tamano_bytes, d.registro_id, d.cargado_por
                          FROM siglim.documentos d JOIN siglim.tipos_documento td ON td.id = d.tipo_documento_id
                         WHERE d.id = :id
                        """).param("id", foto.id()).query().singleRow();
        assertThat(fila.get("codigo")).isEqualTo("EVIDENCIA");
        assertThat((String) fila.get("s3_clave")).startsWith("liga/" + LIGA + "/evidencias/" + expediente + "/" + foto.id());
        assertThat(((String) fila.get("sha256")).strip()).matches("[0-9a-f]{64}");
        assertThat(fila.get("tamano_bytes")).isEqualTo(JPEG.length);
        assertThat(fila.get("registro_id")).isNull();
        assertThat(almacenamiento.objetos()).containsKey((String) fila.get("s3_clave"));

        assertThat(evidencias.listar(expediente)).extracting(EvidenciaDto::id).containsExactly(foto.id(), acta.id());

        EnlaceTemporal enlace = evidencias.enlace(expediente, foto.id());
        assertThat(enlace.url()).startsWith("https://").contains("X-Amz-Expires=60");
        assertThat(enlace.expiraEn()).isBetween(java.time.OffsetDateTime.now().plusSeconds(50),
                java.time.OffsetDateTime.now().plusSeconds(61));

        List<String> auditoria = jdbc.sql("""
                        SELECT accion || ' ' || modulo || ' ' || coalesce(detalle::text, '')
                          FROM siglim.auditoria WHERE entidad = 'documentos' AND detalle ->> 'expedienteId' = :expediente
                        """).param("expediente", expediente.toString()).query(String.class).list();
        assertThat(auditoria).extracting(linea -> linea.substring(0, linea.indexOf(' ')))
                .containsExactlyInAnyOrder("CARGAR_EVIDENCIA", "CARGAR_EVIDENCIA", "CONSULTAR_EVIDENCIA");
        assertThat(auditoria).allMatch(linea -> linea.contains(" M-09 "));
        assertThat(String.join("\n", auditoria)).doesNotContain("https://", "amazonaws", "X-Amz", "sha256",
                "liga/" + LIGA, enlace.url());
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.documentos WHERE url LIKE '%X-Amz%'")
                .query(Integer.class).single()).as("la URL prefirmada no se guarda").isZero();
    }

    @Test
    @DisplayName("RF-059: un archivo que no es JPEG, PNG, WebP ni PDF responde 415 sin fila ni objeto en S3")
    void tipoPorFirma() {
        UUID expediente = expediente(temporada(), "EN_REVISION");
        iniciarSesion(perfilDeLiga("COMISION_DISCIPLINARIA"));
        int objetos = almacenamiento.objetos().size();

        assertThatThrownBy(() -> evidencias.cargar(expediente, "Esto no es una imagen".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOfSatisfying(ArchivoRechazadoException.class,
                        error -> assertThat(error.estado()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE));
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.documentos WHERE expediente_id = :expediente")
                .param("expediente", expediente).query(Integer.class).single()).isZero();
        assertThat(almacenamiento.objetos()).hasSize(objetos);
    }

    @Test
    @DisplayName("RF-059 [PROPUESTA]: un expediente resuelto responde 409 RF-059 sin subir nada")
    void expedienteResuelto() {
        UUID expediente = expediente(temporada(), "RESUELTO");
        iniciarSesion(perfilDeLiga("COMISION_DISCIPLINARIA"));
        int objetos = almacenamiento.objetos().size();

        assertThatThrownBy(() -> evidencias.cargar(expediente, JPEG))
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error -> assertThat(error.codigo()).isEqualTo("RF-059"));
        assertThat(almacenamiento.objetos()).hasSize(objetos);
    }

    @Test
    @DisplayName("VAL-015 · VAL-024: la Directiva no carga (403) ni ve evidencias (404); un expediente inexistente es 404")
    void ambito() {
        UUID expediente = expediente(temporada(), "ABIERTO");
        iniciarSesion(perfilDeLiga("COMISION_DISCIPLINARIA"));
        EvidenciaDto foto = evidencias.cargar(expediente, JPEG);
        assertThatThrownBy(() -> evidencias.cargar(UUID.randomUUID(), JPEG))
                .isInstanceOf(RecursoNoEncontradoException.class);

        iniciarSesion(perfilDeDirectiva());
        assertThatThrownBy(() -> evidencias.cargar(expediente, JPEG))
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error -> assertThat(error.codigo()).isEqualTo(ErroresTecnicos.SIN_PERMISO));
        assertThatThrownBy(() -> evidencias.listar(expediente)).isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> evidencias.enlace(expediente, foto.id()))
                .isInstanceOf(RecursoNoEncontradoException.class);

        // El Presidente (CONSULTAR en LIGA) consulta, pero el enlace exige que la evidencia sea del expediente.
        iniciarSesion(perfilDeLiga("PRESIDENTE"));
        assertThat(evidencias.listar(expediente)).hasSize(1);
        UUID otroExpediente = expediente(temporada(), "ABIERTO");
        assertThatThrownBy(() -> evidencias.enlace(otroExpediente, foto.id()))
                .isInstanceOf(RecursoNoEncontradoException.class);
        assertThat(AlmacenamientoEnMemoriaPrueba.VIGENCIA_ENLACE.toSeconds()).isEqualTo(60);
    }

    // ── Escenario ───────────────────────────────────────────────────────────────────────────────

    private UUID temporada() {
        return jdbc.sql("""
                        INSERT INTO siglim.temporadas (liga_id, nombre, fecha_inicio)
                        VALUES (:liga, :nombre, DATE '2035-08-01') RETURNING id
                        """)
                .param("liga", LIGA).param("nombre", "Temporada evidencias " + UUID.randomUUID())
                .query(UUID.class).single();
    }

    private UUID expediente(UUID temporada, String estado) {
        return jdbc.sql("""
                        INSERT INTO siglim.expedientes (liga_id, temporada_id, folio, origen, estado, descripcion)
                        VALUES (:liga, :temporada, :folio, 'MANUAL', CAST(:estado AS siglim.estado_expediente),
                                'Expediente de prueba')
                        RETURNING id
                        """)
                .param("liga", LIGA).param("temporada", temporada)
                .param("folio", "EV-" + ThreadLocalRandom.current().nextInt(1_000_000_000))
                .param("estado", estado).query(UUID.class).single();
    }

    private UUID perfilDeLiga(String rol) {
        UUID perfil = crearPerfil();
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, id, liga_id, 'LIGA' FROM siglim.roles WHERE codigo = :rol
                        """)
                .param("perfil", perfil).param("rol", rol).update();
        return perfil;
    }

    private UUID perfilDeDirectiva() {
        UUID club = jdbc.sql("INSERT INTO siglim.clubes (liga_id, nombre) VALUES (:liga, :nombre) RETURNING id")
                .param("liga", LIGA).param("nombre", "Club Evidencias " + UUID.randomUUID()).query(UUID.class).single();
        UUID perfil = crearPerfil();
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito, club_id)
                        SELECT :perfil, id, liga_id, 'CLUB', :club FROM siglim.roles WHERE codigo = 'DIRECTIVA_CLUB'
                        """)
                .param("perfil", perfil).param("club", club).update();
        return perfil;
    }

    private UUID crearPerfil() {
        return jdbc.sql("INSERT INTO siglim.perfiles (nombre_mostrado) VALUES ('Prueba evidencias') RETURNING id")
                .query(UUID.class).single();
    }

    private static void iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
    }
}

package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.EnlaceTemporal;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
import mx.tecnm.morelia.siglim.compartido.error.ArchivoRechazadoException;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.EvidenciaDto.PerfilDto;
import mx.tecnm.morelia.siglim.seguridad.ArnesAutorizacionEndpoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.util.unit.DataSize;

/** Contrato HTTP de las evidencias de un expediente (convenciones de API §6.9 y §7; B-18.1). */
@WebMvcTest(controllers = EvidenciaExpedienteController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import(SeguridadPrueba.class)
class EvidenciaExpedienteControllerTest {

    private static final UUID EXPEDIENTE = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    private static final UUID EVIDENCIA = UUID.fromString("d0000000-0000-4000-8000-000000000001");
    private static final String EVIDENCIAS = "/api/v1/expedientes/" + EXPEDIENTE + "/evidencias";
    private static final String ENLACE = EVIDENCIAS + "/" + EVIDENCIA + "/enlace";
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 'J', 'F'};
    private static final EvidenciaDto CARGADA = new EvidenciaDto(EVIDENCIA, EXPEDIENTE, "image/jpeg", 183204,
            new PerfilDto(SeguridadPrueba.PERFIL_ID, "Comisión"), OffsetDateTime.parse("2026-11-30T12:00:00-06:00"));

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private EvidenciasExpedienteService servicio;

    private final String autorizacion = "Bearer " + SeguridadPrueba.tokenValido();

    private static MockMultipartFile archivo() {
        return new MockMultipartFile("archivo", "video-de-la-rina.png", "image/png", JPEG);
    }

    @Test
    @DisplayName("RF-059: POST multipart responde 201 sin Location, con no-store y sin datos de S3")
    void cargar() {
        given(servicio.cargar(eq(EXPEDIENTE), any(byte[].class))).willReturn(CARGADA);

        MvcTestResult resultado = cargar(archivo());

        assertThat(resultado).hasStatus(HttpStatus.CREATED);
        assertThat(resultado).doesNotContainHeader(HttpHeaders.LOCATION);
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.id").isEqualTo(EVIDENCIA.toString());
        assertThat(resultado).bodyJson().extractingPath("$.expedienteId").isEqualTo(EXPEDIENTE.toString());
        assertThat(resultado).bodyJson().extractingPath("$.tipoMime").isEqualTo("image/jpeg");
        assertThat(resultado).bodyJson().extractingPath("$.tamanoBytes").isEqualTo(183204);
        assertThat(resultado).bodyJson().extractingPath("$.cargadoPor.nombre").isEqualTo("Comisión");
        assertThat(resultado).bodyJson().extractingPath("$.cargadoEn").isEqualTo("2026-11-30T12:00:00-06:00");
        sinDatosDeS3(resultado);
        ArgumentCaptor<byte[]> bytes = ArgumentCaptor.forClass(byte[].class);
        Mockito.verify(servicio).cargar(eq(EXPEDIENTE), bytes.capture());
        assertThat(bytes.getValue()).isEqualTo(JPEG);
    }

    @Test
    @DisplayName("RF-059: sin la parte archivo llega al servicio con null y responde 400 VALIDACION")
    void cargarSinArchivo() {
        given(servicio.cargar(eq(EXPEDIENTE), isNull())).willThrow(ReglaNegocioException.invalida(
                ErroresTecnicos.VALIDACION, "Selecciona el archivo de la evidencia."));

        MvcTestResult resultado = cargar(null);

        assertThat(resultado).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo(ErroresTecnicos.VALIDACION);
    }

    @Test
    @DisplayName("RF-059: 413 ARCHIVO_DEMASIADO_GRANDE y 415 TIPO_ARCHIVO_NO_PERMITIDO en RFC 9457")
    void cargarArchivoRechazado() {
        given(servicio.cargar(eq(EXPEDIENTE), any(byte[].class)))
                .willThrow(ArchivoRechazadoException.demasiadoGrande(DataSize.ofMegabytes(5)))
                .willThrow(ArchivoRechazadoException.tipoNoPermitido());

        MvcTestResult grande = cargar(archivo());
        MvcTestResult tipo = cargar(archivo());

        assertThat(grande).hasStatus(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(grande).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(grande).bodyJson().extractingPath("$.codigo").isEqualTo(ErroresTecnicos.ARCHIVO_DEMASIADO_GRANDE);
        assertThat(tipo).hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(tipo).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(tipo).bodyJson().extractingPath("$.codigo").isEqualTo(ErroresTecnicos.TIPO_ARCHIVO_NO_PERMITIDO);
    }

    @Test
    @DisplayName("RF-059: un cuerpo JSON responde 415 FORMATO_NO_SOPORTADO sin llegar al servicio")
    void cargarConJson() {
        MvcTestResult resultado = mvc.post().uri(EVIDENCIAS).header(HttpHeaders.AUTHORIZATION, autorizacion)
                .contentType(MediaType.APPLICATION_JSON).content("{}").exchange();

        assertThat(resultado).hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo(ErroresTecnicos.FORMATO_NO_SOPORTADO);
        Mockito.verifyNoInteractions(servicio);
    }

    @Test
    @DisplayName("RF-059: un expediente resuelto responde 409 RF-059 en RFC 9457")
    void cargarEnExpedienteResuelto() {
        given(servicio.cargar(eq(EXPEDIENTE), any(byte[].class))).willThrow(ReglaNegocioException.conflicto("RF-059",
                "El expediente EXP-0001 está resuelto: solo se agregan evidencias mientras está abierto, en revisión o en recurso."));

        MvcTestResult resultado = cargar(archivo());

        assertThat(resultado).hasStatus(HttpStatus.CONFLICT);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("RF-059");
    }

    @Test
    @DisplayName("RF-059: GET lista las evidencias con no-store y sin datos de S3")
    void listar() {
        given(servicio.listar(EXPEDIENTE)).willReturn(List.of(CARGADA));

        MvcTestResult resultado = mvc.get().uri(EVIDENCIAS).header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatus(HttpStatus.OK);
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$[0].id").isEqualTo(EVIDENCIA.toString());
        sinDatosDeS3(resultado);
    }

    @Test
    @DisplayName("RNF-018: GET enlace responde 200 { url, expiraEn } con Cache-Control no-store")
    void enlace() {
        given(servicio.enlace(EXPEDIENTE, EVIDENCIA)).willReturn(new EnlaceTemporal(
                "https://siglim-documentos-prueba.s3.us-east-2.amazonaws.com/liga/x.jpg?X-Amz-Expires=60",
                OffsetDateTime.parse("2026-11-30T12:01:00-06:00")));

        MvcTestResult resultado = mvc.get().uri(ENLACE).header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatus(HttpStatus.OK);
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.url").asString().contains("X-Amz-Expires=60");
        assertThat(resultado).bodyJson().extractingPath("$.expiraEn").isEqualTo("2026-11-30T12:01:00-06:00");
    }

    // ── Seguridad (RNF-003) ───────────────────────────────────────────────────────────────────

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/expedientes/{id}/evidencias")
    Stream<DynamicTest> seguridadCargar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, "/api/v1/expedientes/{id}/evidencias", EXPEDIENTE)
                .cuerpoMultipart(archivo(), Map.of())
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.cargar(eq(EXPEDIENTE), any(byte[].class))).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/expedientes/{id}/evidencias")
    Stream<DynamicTest> seguridadListar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/expedientes/{id}/evidencias", EXPEDIENTE)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.listar(EXPEDIENTE)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/expedientes/{id}/evidencias/{evidenciaId}/enlace")
    Stream<DynamicTest> seguridadEnlace() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/expedientes/{id}/evidencias/{evidenciaId}/enlace", EXPEDIENTE,
                        EVIDENCIA)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.enlace(EXPEDIENTE, EVIDENCIA)).willThrow(error))
                .pruebas();
    }

    private MvcTestResult cargar(MockMultipartFile archivo) {
        var peticion = mvc.post().uri(EVIDENCIAS).header(HttpHeaders.AUTHORIZATION, autorizacion).multipart();
        if (archivo != null) {
            peticion.file(archivo);
        }
        return peticion.exchange();
    }

    private static void sinDatosDeS3(MvcTestResult resultado) {
        String cuerpo;
        try {
            cuerpo = resultado.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 siempre está disponible", e);
        }
        assertThat(cuerpo).doesNotContain("s3Bucket", "s3Clave", "\"url\"", "sha256", "amazonaws", "video-de-la-rina");
    }
}

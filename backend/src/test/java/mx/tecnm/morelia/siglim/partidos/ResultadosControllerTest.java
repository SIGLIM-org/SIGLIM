package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.partidos.ResultadoVersionDto.ResolucionDto;
import mx.tecnm.morelia.siglim.seguridad.ArnesAutorizacionEndpoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Contrato HTTP de las versiones del resultado oficial y su corrección por resolución (convenciones
 * de API §6.8) con la cadena de seguridad real.
 *
 * <p>Refs: H-28.1, RF-052, RN-024, VAL-010, VAL-015, VAL-024
 */
@WebMvcTest(controllers = ResultadosController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import(SeguridadPrueba.class)
class ResultadosControllerTest {

    private static final UUID PARTIDO = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID RESOLUCION = UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final String BASE = "/api/v1/partidos/{id}/resultados";
    private static final String RUTA = "/api/v1/partidos/" + PARTIDO + "/resultados";
    private static final String AUTORIZACION = "Bearer " + SeguridadPrueba.tokenValido();
    private static final String CUERPO = """
            {"resolucionId":"%s","golesLocal":0,"golesVisitante":3,"porDefault":true,
             "motivo":"Alineación indebida del equipo local"}
            """.formatted(RESOLUCION);
    private static final List<ResultadoVersionDto> VERSIONES = List.of(
            new ResultadoVersionDto(UUID.randomUUID(), 2, true, 0, 3, null, null, true, OrigenResultado.RESOLUCION,
                    null, new ResolucionDto(RESOLUCION, "EXP-2031-0004"), "Alineación indebida del equipo local",
                    OffsetDateTime.parse("2031-03-12T10:00:00-06:00"), new ReferenciaDto(UUID.randomUUID(), "Comisión")),
            new ResultadoVersionDto(UUID.randomUUID(), 1, false, 2, 1, null, null, false, OrigenResultado.CEDULA,
                    UUID.randomUUID(), null, "Cédula aprobada por el árbitro",
                    OffsetDateTime.parse("2031-03-10T13:00:00-06:00"), null));

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private ResultadosService servicio;

    private MvcTestResult post(String cuerpo) {
        return mvc.post().uri(RUTA).header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo).exchange();
    }

    @Test
    @DisplayName("RF-052: GET /partidos/{id}/resultados lista las versiones con la vigente primero, sin caché")
    void versiones() {
        given(servicio.versiones(PARTIDO)).willReturn(VERSIONES);

        MvcTestResult resultado = mvc.get().uri(RUTA).header(HttpHeaders.AUTHORIZATION, AUTORIZACION).exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$[0].version").isEqualTo(2);
        assertThat(resultado).bodyJson().extractingPath("$[0].vigente").isEqualTo(true);
        assertThat(resultado).bodyJson().extractingPath("$[0].origen").isEqualTo("RESOLUCION");
        assertThat(resultado).bodyJson().extractingPath("$[0].resolucion.folio").isEqualTo("EXP-2031-0004");
        assertThat(resultado).bodyJson().extractingPath("$[1].vigente").isEqualTo(false);
        assertThat(resultado).bodyJson().extractingPath("$[1].origen").isEqualTo("CEDULA");
        assertThat(resultado).bodyJson().extractingPath("$[1].registradoPor").isNull();
    }

    @Test
    @DisplayName("RF-052: POST /partidos/{id}/resultados responde 201 con las versiones y Location")
    void corregir() {
        given(servicio.corregir(eq(PARTIDO), any(CorregirResultadoRequest.class))).willReturn(VERSIONES);

        MvcTestResult resultado = post(CUERPO);

        assertThat(resultado).hasStatus(HttpStatus.CREATED).hasHeader(HttpHeaders.LOCATION, RUTA)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$[0].golesVisitante").isEqualTo(3);
        verify(servicio).corregir(PARTIDO, new CorregirResultadoRequest(RESOLUCION, 0, 3, null, null, true,
                "Alineación indebida del equipo local"));
    }

    @Test
    @DisplayName("VAL-010: corregir sin resolución responde 403 con el código del ERS")
    void sinResolucion() {
        given(servicio.corregir(eq(PARTIDO), any(CorregirResultadoRequest.class))).willThrow(
                ReglaNegocioException.prohibida("VAL-010",
                        "Un resultado oficial solo se corrige con la resolución disciplinaria que lo ordena."));

        MvcTestResult resultado = post("""
                {"golesLocal":0,"golesVisitante":3,"motivo":"Alineación indebida del equipo local"}
                """);

        assertThat(resultado).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("VAL-010");
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/partidos/{id}/resultados")
    Stream<DynamicTest> seguridadVersiones() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, BASE, PARTIDO)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.versiones(PARTIDO)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/partidos/{id}/resultados")
    Stream<DynamicTest> seguridadCorregir() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, BASE, PARTIDO)
                .cuerpoJson(CUERPO)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.corregir(eq(PARTIDO),
                        any(CorregirResultadoRequest.class))).willThrow(error))
                .pruebas();
    }
}

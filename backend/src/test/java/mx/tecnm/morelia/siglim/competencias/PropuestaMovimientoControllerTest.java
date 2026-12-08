package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.CategoriaOmitidaDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.MovimientoDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.ReglasMovimientoDto;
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
 * Contrato HTTP de la propuesta de ascensos y descensos (convenciones de API §6.10) con la cadena de
 * seguridad real.
 *
 * <p>Refs: B-24.1, RF-069 a RF-075, VAL-015, RN-021, DEC-312 a DEC-316
 */
@WebMvcTest(controllers = PropuestaMovimientoController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import(SeguridadPrueba.class)
class PropuestaMovimientoControllerTest {

    private static final UUID TEMPORADA = UUID.fromString("51000000-0000-4000-8000-000000000001");
    private static final UUID PROPUESTA = UUID.fromString("54000000-0000-4000-8000-000000000001");
    private static final ReferenciaDto PRIMERA = new ReferenciaDto(UUID.randomUUID(), "Primera");
    private static final ReferenciaDto SEGUNDA = new ReferenciaDto(UUID.randomUUID(), "Segunda");
    private static final String CUERPO = """
            {"decision": "VALIDADA", "motivo": "Coincide con la tabla final"}
            """;

    private static final PropuestaMovimientoDto PENDIENTE = new PropuestaMovimientoDto(PROPUESTA,
            new ReferenciaDto(TEMPORADA, "Temporada 2031"), EstadoPropuestaMovimiento.PROPUESTA,
            new ReglasMovimientoDto(3, true, 2, 2), new ReferenciaDto(UUID.randomUUID(), "Programador"),
            OffsetDateTime.parse("2031-12-01T10:00:00-06:00"), null, null, null,
            List.of(new MovimientoDto(new ReferenciaDto(UUID.randomUUID(), "Alfa"), TipoMovimiento.ASCENSO, SEGUNDA,
                            PRIMERA, 1, true, "Tiene adeudos pendientes o vencidos"),
                    new MovimientoDto(new ReferenciaDto(UUID.randomUUID(), "Beta"), TipoMovimiento.ASCENSO, SEGUNDA,
                            PRIMERA, 2, false, null)),
            List.of(new CategoriaOmitidaDto(new ReferenciaDto(UUID.randomUUID(), "Tercera"), "RF-070",
                    "Tercera tiene 2 grupos.")));

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private PropuestaMovimientoService servicio;

    private final String autorizacion = "Bearer " + SeguridadPrueba.tokenValido();

    @Test
    @DisplayName("RF-073: POST /temporadas/{id}/propuestas-movimiento sin cuerpo responde 201 con Location")
    void generar() {
        given(servicio.generar(TEMPORADA)).willReturn(PENDIENTE);

        MvcTestResult resultado = mvc.post().uri("/api/v1/temporadas/" + TEMPORADA + "/propuestas-movimiento")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatus(HttpStatus.CREATED)
                .hasHeader(HttpHeaders.LOCATION, "/api/v1/propuestas-movimiento/" + PROPUESTA)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.estado").isEqualTo("PROPUESTA");
        assertThat(resultado).bodyJson().extractingPath("$.reglas.esDemo").isEqualTo(true);
        assertThat(resultado).bodyJson().extractingPath("$.reglas.equiposAscienden").isEqualTo(2);
        assertThat(resultado).bodyJson().extractingPath("$.categoriasOmitidas[0].motivo")
                .isEqualTo("Tercera tiene 2 grupos.");
        assertThat(resultado).bodyJson().extractingPath("$.movimientos[0].excluido").isEqualTo(true);
        assertThat(resultado).bodyJson().extractingPath("$.movimientos[0].motivoExclusion")
                .isEqualTo("Tiene adeudos pendientes o vencidos");
        assertThat(resultado).bodyJson().extractingPath("$.movimientos[1].categoriaDestino.nombre")
                .isEqualTo("Primera");
    }

    @Test
    @DisplayName("DEC-315: GET /temporadas/{id}/propuestas-movimiento lista sin caché")
    void listar() {
        given(servicio.listar(TEMPORADA)).willReturn(List.of(PENDIENTE));

        MvcTestResult resultado = mvc.get().uri("/api/v1/temporadas/" + TEMPORADA + "/propuestas-movimiento")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$[0].id").isEqualTo(PROPUESTA.toString());
    }

    @Test
    @DisplayName("RF-074: POST /propuestas-movimiento/{id}/resolucion responde 200 con la propuesta resuelta")
    void resolver() {
        given(servicio.resolver(eq(PROPUESTA), eq(new ResolverPropuestaMovimientoRequest(
                DecisionPropuestaMovimiento.VALIDADA, "Coincide con la tabla final")))).willReturn(PENDIENTE);

        MvcTestResult resultado = mvc.post().uri("/api/v1/propuestas-movimiento/" + PROPUESTA + "/resolucion")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).contentType(MediaType.APPLICATION_JSON)
                .content(CUERPO).exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.id").isEqualTo(PROPUESTA.toString());
    }

    @Test
    @DisplayName("RF-074: quien generó la propuesta recibe 403 RF-074")
    void quienGeneraNoResuelve() {
        given(servicio.resolver(eq(PROPUESTA), any())).willThrow(ReglaNegocioException.prohibida("RF-074",
                "Quien generó la propuesta no puede validarla ni observarla."));

        MvcTestResult resultado = mvc.post().uri("/api/v1/propuestas-movimiento/" + PROPUESTA + "/resolucion")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).contentType(MediaType.APPLICATION_JSON)
                .content(CUERPO).exchange();

        assertThat(resultado).hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.codigo")
                .isEqualTo("RF-074");
    }

    @Test
    @DisplayName("RF-070, DEC-316: si no se calcula ninguna categoría responde 409 con categoriasOmitidas")
    void ningunaCategoriaCalculable() {
        given(servicio.generar(TEMPORADA)).willThrow(ReglaNegocioException.conflicto("RF-070",
                "Ninguna categoría se pudo calcular.").con("categoriasOmitidas", List.of(new CategoriaOmitidaDto(
                SEGUNDA, "RF-070", "Segunda tiene 2 partidos de la fase regular sin resultado oficial."))));

        MvcTestResult resultado = mvc.post().uri("/api/v1/temporadas/" + TEMPORADA + "/propuestas-movimiento")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatus(HttpStatus.CONFLICT);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("RF-070");
        assertThat(resultado).bodyJson().extractingPath("$.categoriasOmitidas[0].categoria.nombre")
                .isEqualTo("Segunda");
        assertThat(resultado).bodyJson().extractingPath("$.categoriasOmitidas[0].codigo").isEqualTo("RF-070");
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/temporadas/{id}/propuestas-movimiento")
    Stream<DynamicTest> seguridadGenerar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, "/api/v1/temporadas/{id}/propuestas-movimiento", TEMPORADA)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.generar(TEMPORADA)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/temporadas/{id}/propuestas-movimiento")
    Stream<DynamicTest> seguridadListar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/temporadas/{id}/propuestas-movimiento", TEMPORADA)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.listar(TEMPORADA)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/propuestas-movimiento/{id}")
    Stream<DynamicTest> seguridadConsultar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/propuestas-movimiento/{id}", PROPUESTA)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.consultar(PROPUESTA)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/propuestas-movimiento/{id}/resolucion")
    Stream<DynamicTest> seguridadResolver() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, "/api/v1/propuestas-movimiento/{id}/resolucion", PROPUESTA)
                .cuerpoJson(CUERPO)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.resolver(eq(PROPUESTA), any())).willThrow(error))
                .pruebas();
    }
}

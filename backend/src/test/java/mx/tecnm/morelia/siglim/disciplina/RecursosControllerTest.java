package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.FolioDto;
import mx.tecnm.morelia.siglim.seguridad.ArnesAutorizacionEndpoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.mockito.ArgumentCaptor;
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

/** Contrato HTTP de los recursos de inconformidad (convenciones de API §5.1 y §6.9, B-21.1, B-21.2) con la seguridad real. */
@WebMvcTest(controllers = RecursosController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import(SeguridadPrueba.class)
class RecursosControllerTest {

    private static final UUID EXPEDIENTE = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    private static final UUID RESOLUCION = UUID.fromString("a2000000-0000-4000-8000-000000000001");
    private static final UUID RESOLUCION_FINAL = UUID.fromString("a2000000-0000-4000-8000-000000000002");
    private static final UUID RECURSO = UUID.fromString("a4000000-0000-4000-8000-000000000001");
    private static final UUID CLUB = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final String CUERPO_RECURSO = """
            { "clubId": "%s", "motivo": "La expulsión no está acreditada en la cédula." }
            """.formatted(CLUB);
    private static final String CUERPO_RESOLUCION = """
            { "fundamentos": "Se confirma la resolución de primera instancia." }
            """;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private RecursosService servicio;

    private final String autorizacion = "Bearer " + SeguridadPrueba.tokenValido();

    @Test
    @DisplayName("RF-067: POST /expedientes/{id}/recursos responde 201 con el recurso y su plazo «No oficial»")
    void interponer() {
        ArgumentCaptor<InterponerRecursoRequest> peticion = ArgumentCaptor.forClass(InterponerRecursoRequest.class);
        given(servicio.interponer(eq(EXPEDIENTE), peticion.capture())).willReturn(recurso(EstadoRecurso.INTERPUESTO, null));

        MvcTestResult resultado = mvc.post().uri("/api/v1/expedientes/" + EXPEDIENTE + "/recursos")
                .header(HttpHeaders.AUTHORIZATION, autorizacion)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO_RECURSO).exchange();

        assertThat(resultado).hasStatus(HttpStatus.CREATED);
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).doesNotContainHeader(HttpHeaders.LOCATION);
        assertThat(peticion.getValue()).isEqualTo(
                new InterponerRecursoRequest(CLUB, "La expulsión no está acreditada en la cédula."));
        assertThat(resultado).bodyJson().extractingPath("$.estado").isEqualTo("INTERPUESTO");
        assertThat(resultado).bodyJson().extractingPath("$.expediente.folio").isEqualTo("EXP-2035-0001");
        assertThat(resultado).bodyJson().extractingPath("$.plazo.diasHabiles").isEqualTo(3);
        assertThat(resultado).bodyJson().extractingPath("$.plazo.fechaLimite").isEqualTo("2035-09-12");
        assertThat(resultado).bodyJson().extractingPath("$.plazo.noOficial").isEqualTo(true);
        assertThat(resultado).bodyJson().extractingPath("$.club.nombre").isEqualTo("Club Halcones");
        assertThat(resultado).bodyJson().doesNotHavePath("$.resolucionFinalId");
    }

    @Test
    @DisplayName("RF-067: fuera de plazo responde 409 con el código RF-067 y la fecha límite")
    void interponerFueraDePlazo() {
        given(servicio.interponer(eq(EXPEDIENTE), any())).willThrow(ReglaNegocioException.conflicto("RF-067",
                "El plazo para interponer el recurso venció el 2035-09-12.").con("fechaLimite", "2035-09-12"));

        MvcTestResult resultado = mvc.post().uri("/api/v1/expedientes/" + EXPEDIENTE + "/recursos")
                .header(HttpHeaders.AUTHORIZATION, autorizacion)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO_RECURSO).exchange();

        assertThat(resultado).hasStatus(HttpStatus.CONFLICT);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("RF-067");
        assertThat(resultado).bodyJson().extractingPath("$.fechaLimite").isEqualTo("2035-09-12");
    }

    @Test
    @DisplayName("RF-067: POST /recursos/{id}/resolucion responde 200 con el recurso resuelto")
    void resolver() {
        ArgumentCaptor<ResolverRecursoRequest> peticion = ArgumentCaptor.forClass(ResolverRecursoRequest.class);
        given(servicio.resolver(eq(RECURSO), peticion.capture()))
                .willReturn(recurso(EstadoRecurso.RESUELTO, RESOLUCION_FINAL));

        MvcTestResult resultado = mvc.post().uri("/api/v1/recursos/" + RECURSO + "/resolucion")
                .header(HttpHeaders.AUTHORIZATION, autorizacion)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO_RESOLUCION).exchange();

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(peticion.getValue().fundamentos()).isEqualTo("Se confirma la resolución de primera instancia.");
        assertThat(resultado).bodyJson().extractingPath("$.estado").isEqualTo("RESUELTO");
        assertThat(resultado).bodyJson().extractingPath("$.resolucionFinalId").isEqualTo(RESOLUCION_FINAL.toString());
    }

    @Test
    @DisplayName("UI-017: GET /recursos responde la página del ámbito con el filtro de estado")
    void listar() {
        given(servicio.listar(EstadoRecurso.INTERPUESTO, 0, 20))
                .willReturn(Pagina.de(List.of(recurso(EstadoRecurso.INTERPUESTO, null)), 0, 20, 1));

        MvcTestResult resultado = mvc.get().uri("/api/v1/recursos?estado=INTERPUESTO")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.totalElementos").isEqualTo(1);
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].plazo.fechaLimite").isEqualTo("2035-09-12");
    }

    @Test
    @DisplayName("UI-017: un estado de recurso que no existe responde 400")
    void listarEstadoInvalido() {
        MvcTestResult resultado = mvc.get().uri("/api/v1/recursos?estado=DESCONOCIDO")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("UI-017: GET /expedientes/{id}/plazo-recurso responde el plazo restante y los clubes")
    void plazo() {
        given(servicio.plazoDe(EXPEDIENTE)).willReturn(new PlazoRecursoExpedienteDto(
                new FolioDto(EXPEDIENTE, "EXP-2035-0001"), RESOLUCION, new PlazoRecurso(3, LocalDate.of(2035, 9, 12), true),
                2, false, List.of(new ReferenciaDto(CLUB, "Club Halcones"))));

        MvcTestResult resultado = mvc.get().uri("/api/v1/expedientes/" + EXPEDIENTE + "/plazo-recurso")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.diasHabilesRestantes").isEqualTo(2);
        assertThat(resultado).bodyJson().extractingPath("$.vencido").isEqualTo(false);
        assertThat(resultado).bodyJson().extractingPath("$.plazo.noOficial").isEqualTo(true);
        assertThat(resultado).bodyJson().extractingPath("$.clubes[0].nombre").isEqualTo("Club Halcones");
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/recursos")
    Stream<DynamicTest> seguridadListar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/recursos")
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.listar(any(), eq(0), eq(20))).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/expedientes/{id}/plazo-recurso")
    Stream<DynamicTest> seguridadPlazo() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/expedientes/{id}/plazo-recurso", EXPEDIENTE)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.plazoDe(EXPEDIENTE)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/expedientes/{id}/recursos")
    Stream<DynamicTest> seguridadInterponer() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, "/api/v1/expedientes/{id}/recursos", EXPEDIENTE)
                .cuerpoJson(CUERPO_RECURSO)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.interponer(eq(EXPEDIENTE), any())).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/recursos/{id}/resolucion")
    Stream<DynamicTest> seguridadResolver() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, "/api/v1/recursos/{id}/resolucion", RECURSO)
                .cuerpoJson(CUERPO_RESOLUCION)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.resolver(eq(RECURSO), any())).willThrow(error))
                .pruebas();
    }

    private static RecursoDto recurso(EstadoRecurso estado, UUID resolucionFinal) {
        return new RecursoDto(RECURSO, new FolioDto(EXPEDIENTE, "EXP-2035-0001"), RESOLUCION,
                new ReferenciaDto(CLUB, "Club Halcones"), "La expulsión no está acreditada en la cédula.", estado,
                OffsetDateTime.parse("2035-09-10T10:00:00-06:00"), new PlazoRecurso(3, LocalDate.of(2035, 9, 12), true),
                resolucionFinal);
    }
}

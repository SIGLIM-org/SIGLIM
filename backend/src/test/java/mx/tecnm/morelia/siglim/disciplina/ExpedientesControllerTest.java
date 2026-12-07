package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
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

/** Contrato HTTP de expedientes y sanciones (convenciones de API §6.9, H-27.2) con la seguridad real. */
@WebMvcTest(controllers = ExpedientesController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import(SeguridadPrueba.class)
class ExpedientesControllerTest {

    private static final UUID EXPEDIENTE = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    private static final UUID TEMPORADA = UUID.fromString("c0000000-0000-4000-8000-000000000001");
    private static final UUID ARTICULO = UUID.fromString("a1000000-0000-4000-8000-000000000001");
    private static final UUID JUGADOR = UUID.fromString("21000000-0000-4000-8000-000000000001");
    private static final UUID SANCION = UUID.fromString("a3000000-0000-4000-8000-000000000001");
    private static final UUID EQUIPO = UUID.fromString("44000000-0000-4000-8000-000000000001");
    private static final UUID CLUB = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID CATEGORIA = UUID.fromString("b0000000-0000-4000-8000-000000000001");
    private static final String CUERPO_MANUAL = """
            { "temporadaId": "%s", "descripcion": "Protesta por alineación indebida" }
            """.formatted(TEMPORADA);
    private static final String CUERPO_RESOLUCION = """
            { "articuloId": "%s", "fundamentos": "Conducta acreditada.", "sinSancion": false,
              "sanciones": [ { "tipo": "SUSPENSION_PARTIDOS", "sujeto": "JUGADOR", "personaId": "%s", "partidos": 2,
                               "monto": 150.50, "vigenteDesde": "2035-09-15" } ] }
            """.formatted(ARTICULO, JUGADOR);

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private ExpedientesService servicio;

    private final String autorizacion = "Bearer " + SeguridadPrueba.tokenValido();

    @Test
    @DisplayName("RF-057: GET /expedientes pasa los filtros y responde la página con no-store")
    void listar() {
        ArgumentCaptor<FiltroExpedientes> filtro = ArgumentCaptor.forClass(FiltroExpedientes.class);
        given(servicio.listar(filtro.capture())).willReturn(Pagina.de(List.of(new ExpedienteResumenDto(EXPEDIENTE,
                "EXP-2035-0001", OrigenExpediente.INCIDENCIA, EstadoExpediente.ABIERTO,
                OffsetDateTime.parse("2035-09-01T10:00:00-06:00"), new ReferenciaDto(TEMPORADA, "Temporada 2035"),
                null, null, List.of())), 1, 10, 11));

        MvcTestResult resultado = mvc.get().uri("/api/v1/expedientes?estado=ABIERTO&temporadaId=" + TEMPORADA
                        + "&pagina=1&tamano=10").header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].folio").isEqualTo("EXP-2035-0001");
        assertThat(resultado).bodyJson().extractingPath("$.totalElementos").isEqualTo(11);
        assertThat(filtro.getValue()).isEqualTo(new FiltroExpedientes(EstadoExpediente.ABIERTO, TEMPORADA, 1, 10));
    }

    @Test
    @DisplayName("400: un estado que no existe no llega al servicio")
    void listarEstadoInvalido() {
        MvcTestResult resultado = mvc.get().uri("/api/v1/expedientes?estado=PERDIDO")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatus(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(servicio);
    }

    @Test
    @DisplayName("RF-062: GET /expedientes/{id} responde el detalle con resoluciones y acciones")
    void consultar() {
        given(servicio.consultar(EXPEDIENTE)).willReturn(expediente(EstadoExpediente.RESUELTO));

        MvcTestResult resultado = mvc.get().uri("/api/v1/expedientes/" + EXPEDIENTE)
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).bodyJson().extractingPath("$.resoluciones[0].articulo.numero").isEqualTo("48");
        assertThat(resultado).bodyJson().extractingPath("$.resoluciones[0].sanciones[0].vigenteDesde")
                .isEqualTo("2035-09-15");
        assertThat(resultado).bodyJson().extractingPath("$.resoluciones[0].sanciones[0].estado").isEqualTo("VIGENTE");
    }

    @Test
    @DisplayName("RF-057: POST /expedientes responde 201 con Location")
    void abrirManual() {
        ArgumentCaptor<CrearExpedienteRequest> peticion = ArgumentCaptor.forClass(CrearExpedienteRequest.class);
        given(servicio.abrirManual(peticion.capture())).willReturn(expediente(EstadoExpediente.ABIERTO));

        MvcTestResult resultado = mvc.post().uri("/api/v1/expedientes").header(HttpHeaders.AUTHORIZATION, autorizacion)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO_MANUAL).exchange();

        assertThat(resultado).hasStatus(HttpStatus.CREATED);
        assertThat(resultado).hasHeader(HttpHeaders.LOCATION, "/api/v1/expedientes/" + EXPEDIENTE);
        assertThat(peticion.getValue()).isEqualTo(new CrearExpedienteRequest(TEMPORADA, "Protesta por alineación indebida"));
    }

    @Test
    @DisplayName("RF-062: POST /expedientes/{id}/revision responde 200 sin cuerpo de petición")
    void iniciarRevision() {
        given(servicio.iniciarRevision(EXPEDIENTE)).willReturn(expediente(EstadoExpediente.EN_REVISION));

        MvcTestResult resultado = mvc.post().uri("/api/v1/expedientes/" + EXPEDIENTE + "/revision")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).bodyJson().extractingPath("$.estado").isEqualTo("EN_REVISION");
    }

    @Test
    @DisplayName("RF-062 · RF-063: POST /expedientes/{id}/resoluciones lee fechas y montos y responde 201 con Location")
    void resolver() {
        ArgumentCaptor<ResolverExpedienteRequest> peticion = ArgumentCaptor.forClass(ResolverExpedienteRequest.class);
        given(servicio.resolver(eq(EXPEDIENTE), peticion.capture())).willReturn(expediente(EstadoExpediente.RESUELTO));

        MvcTestResult resultado = mvc.post().uri("/api/v1/expedientes/" + EXPEDIENTE + "/resoluciones")
                .header(HttpHeaders.AUTHORIZATION, autorizacion)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO_RESOLUCION).exchange();

        assertThat(resultado).hasStatus(HttpStatus.CREATED);
        assertThat(resultado).hasHeader(HttpHeaders.LOCATION, "/api/v1/expedientes/" + EXPEDIENTE);
        assertThat(peticion.getValue().articuloId()).isEqualTo(ARTICULO);
        assertThat(peticion.getValue().sinSancion()).isFalse();
        assertThat(peticion.getValue().sanciones()).singleElement().satisfies(sancion -> {
            assertThat(sancion.tipo()).isEqualTo(TipoSancion.SUSPENSION_PARTIDOS);
            assertThat(sancion.sujeto()).isEqualTo(SujetoSancion.JUGADOR);
            assertThat(sancion.personaId()).isEqualTo(JUGADOR);
            assertThat(sancion.partidos()).isEqualTo(2);
            assertThat(sancion.monto()).isEqualByComparingTo("150.50");
            assertThat(sancion.vigenteDesde()).isEqualTo(LocalDate.of(2035, 9, 15));
        });
    }

    @Test
    @DisplayName("RF-064: GET /sanciones pasa vigente, sujeto y temporada al servicio")
    void listarSanciones() {
        ArgumentCaptor<FiltroSanciones> filtro = ArgumentCaptor.forClass(FiltroSanciones.class);
        given(servicio.listarSanciones(filtro.capture())).willReturn(Pagina.de(List.of(sancion()), 0, 20, 1));

        MvcTestResult resultado = mvc.get().uri("/api/v1/sanciones?vigente=true&sujeto=JUGADOR&temporadaId=" + TEMPORADA)
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].expediente.folio").isEqualTo("EXP-2035-0001");
        assertThat(filtro.getValue()).isEqualTo(new FiltroSanciones(true, SujetoSancion.JUGADOR, TEMPORADA, 0, 20));
    }

    @Test
    @DisplayName("RF-066 · B-20.1: GET /sanciones pasa publicada, categoriaId y clubId y responde contexto y acciones")
    void listarSancionesConFiltrosDeCastigados() {
        ArgumentCaptor<FiltroSanciones> filtro = ArgumentCaptor.forClass(FiltroSanciones.class);
        given(servicio.listarSanciones(filtro.capture())).willReturn(Pagina.de(List.of(sancion()), 0, 20, 1));

        MvcTestResult resultado = mvc.get().uri("/api/v1/sanciones?vigente=true&publicada=false&categoriaId=" + CATEGORIA
                        + "&clubId=" + CLUB).header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].contexto.equipo.nombre").isEqualTo("Halcones");
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].contexto.categoria.id")
                .isEqualTo(CATEGORIA.toString());
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].acciones[0]").isEqualTo("PUBLICAR");
        assertThat(filtro.getValue()).isEqualTo(new FiltroSanciones(true, null, null, false, CATEGORIA, CLUB, 0, 20));
    }

    @Test
    @DisplayName("RF-068: POST /sanciones/{id}/publicacion responde 200 con la sanción y no-store; el servicio recibe el id")
    void publicarSancion() {
        given(servicio.publicarSancion(SANCION)).willReturn(sancion());

        MvcTestResult resultado = mvc.post().uri("/api/v1/sanciones/" + SANCION + "/publicacion")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.expediente.folio").isEqualTo("EXP-2035-0001");
        verify(servicio).publicarSancion(SANCION);
    }

    // ── Seguridad (convenciones de API §10) ────────────────────────────────────────────────────

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/expedientes")
    Stream<DynamicTest> seguridadListar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/expedientes")
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.listar(any())).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/expedientes/{id}")
    Stream<DynamicTest> seguridadConsultar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/expedientes/{id}", EXPEDIENTE)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.consultar(EXPEDIENTE)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/expedientes")
    Stream<DynamicTest> seguridadAbrirManual() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, "/api/v1/expedientes")
                .cuerpoJson(CUERPO_MANUAL)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.abrirManual(any())).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/expedientes/{id}/revision")
    Stream<DynamicTest> seguridadRevision() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, "/api/v1/expedientes/{id}/revision", EXPEDIENTE)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.iniciarRevision(EXPEDIENTE)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/expedientes/{id}/resoluciones")
    Stream<DynamicTest> seguridadResolver() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, "/api/v1/expedientes/{id}/resoluciones", EXPEDIENTE)
                .cuerpoJson(CUERPO_RESOLUCION)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.resolver(eq(EXPEDIENTE), any())).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/sanciones")
    Stream<DynamicTest> seguridadSanciones() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/sanciones")
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.listarSanciones(any())).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/sanciones/{id}/publicacion")
    Stream<DynamicTest> seguridadPublicarSancion() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, "/api/v1/sanciones/{id}/publicacion", SANCION)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.publicarSancion(SANCION)).willThrow(error))
                .pruebas();
    }

    // ── Datos ───────────────────────────────────────────────────────────────────────────────────

    private static ExpedienteDto expediente(EstadoExpediente estado) {
        List<ExpedienteDto.ResolucionDto> resoluciones = estado != EstadoExpediente.RESUELTO ? List.of()
                : List.of(new ExpedienteDto.ResolucionDto(UUID.randomUUID(), "PRIMERA",
                        new ExpedienteDto.ArticuloCitadoDto(ARTICULO, "48", "Juego brusco grave"), "Conducta acreditada.",
                        false, OffsetDateTime.parse("2035-09-15T12:00:00-06:00"), List.of(sancion())));
        return new ExpedienteDto(EXPEDIENTE, "EXP-2035-0001", OrigenExpediente.MANUAL, estado, "Protesta",
                OffsetDateTime.parse("2035-09-01T10:00:00-06:00"), new ReferenciaDto(TEMPORADA, "Temporada 2035"),
                null, null, List.of(), resoluciones, List.of());
    }

    private static SancionDto sancion() {
        return new SancionDto(SANCION, TipoSancion.SUSPENSION_PARTIDOS, SujetoSancion.JUGADOR,
                EfectoSancion.HACIA_ADELANTE, new ReferenciaDto(JUGADOR, "Miguel Pantoja"), null, null, 2, 0, null,
                (BigDecimal) null, LocalDate.of(2035, 9, 15), null, EstadoSancion.VIGENTE,
                new ExpedienteDto.FolioDto(EXPEDIENTE, "EXP-2035-0001"),
                new ExpedienteDto.ArticuloCitadoDto(ARTICULO, "48", "Juego brusco grave"), null,
                new SancionDto.ContextoDto(new ReferenciaDto(EQUIPO, "Halcones"), new ReferenciaDto(CLUB, "Club Halcones"),
                        new ReferenciaDto(CATEGORIA, "Libre")),
                List.of(AccionSancion.PUBLICAR));
    }
}

package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.BloqueoDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ClasificadoDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.EquipoLlaveDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.FaseDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.LlaveDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ParametrosLiguillaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.TemporadaDto;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.EmpatePendienteDto;
import mx.tecnm.morelia.siglim.seguridad.ArnesAutorizacionEndpoint;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Contrato HTTP de la liguilla (convenciones de API §6.10) con la cadena de seguridad real.
 *
 * <p>Refs: B-25.1, RF-076, RF-077, RF-078, VAL-011, VAL-015, DEC-291, DEC-295
 */
@WebMvcTest(controllers = LiguillaController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import(SeguridadPrueba.class)
class LiguillaControllerTest {

    private static final UUID GRUPO = UUID.fromString("52000000-0000-4000-8000-000000000001");
    private static final UUID FASE = UUID.fromString("54000000-0000-4000-8000-000000000001");
    private static final UUID FINAL = UUID.fromString("55000000-0000-4000-8000-000000000003");
    private static final ReferenciaDto ALFA = new ReferenciaDto(UUID.fromString("61000000-0000-4000-8000-000000000001"),
            "Alfa");
    private static final ReferenciaDto BETA = new ReferenciaDto(UUID.fromString("61000000-0000-4000-8000-000000000002"),
            "Beta");
    private static final String BASE = "/api/v1/grupos";

    private static final LiguillaDto GUARDADA = new LiguillaDto(new ReferenciaDto(GRUPO, "A"),
            new TemporadaDto(UUID.randomUUID(), "Temporada 2031", EstadoTemporada.ACTIVA),
            new ReferenciaDto(UUID.randomUUID(), "Libre"),
            new ParametrosLiguillaDto(3, true, 2, "PARTIDO_UNICO", true),
            new FaseDto(FASE, "EN_JUEGO", 3, new ReferenciaDto(UUID.randomUUID(), "Programador"),
                    OffsetDateTime.parse("2031-11-30T10:00:00-06:00"), null, null),
            List.of(new ClasificadoDto(1, 1, ALFA, 12), new ClasificadoDto(2, 2, BETA, 10)), 1,
            List.of(new LlaveDto(FINAL, 1, 1, new EquipoLlaveDto(ALFA.id(), "Alfa", 1),
                    new EquipoLlaveDto(BETA.id(), "Beta", 2), null, null, null, true)),
            List.of());

    private static final LiguillaDto VISTA_PREVIA = new LiguillaDto(new ReferenciaDto(GRUPO, "A"),
            new TemporadaDto(UUID.randomUUID(), "Temporada 2031", EstadoTemporada.ACTIVA),
            new ReferenciaDto(UUID.randomUUID(), "Libre"),
            new ParametrosLiguillaDto(3, true, 2, "PARTIDO_UNICO", true), null,
            List.of(new ClasificadoDto(1, 1, ALFA, 12), new ClasificadoDto(2, 2, BETA, 10)), 1,
            List.of(new LlaveDto(null, 1, 1, new EquipoLlaveDto(ALFA.id(), "Alfa", 1),
                    new EquipoLlaveDto(BETA.id(), "Beta", 2), null, null, null, false)),
            List.of(new BloqueoDto("RF-077", "Falta 1 partido de la fase regular por jugarse.")));

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private LiguillaService servicio;

    private final String autorizacion = "Bearer " + SeguridadPrueba.tokenValido();

    private MvcTestResult get() {
        return mvc.get().uri(BASE + "/" + GRUPO + "/liguilla").header(HttpHeaders.AUTHORIZATION, autorizacion)
                .exchange();
    }

    private MvcTestResult post() {
        return mvc.post().uri(BASE + "/" + GRUPO + "/liguilla").header(HttpHeaders.AUTHORIZATION, autorizacion)
                .exchange();
    }

    @Test
    @DisplayName("DEC-295: GET /grupos/{id}/liguilla responde 200 con la vista previa y los bloqueos, sin caché")
    void consultar() {
        given(servicio.consultar(GRUPO)).willReturn(VISTA_PREVIA);

        MvcTestResult resultado = get();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.fase").isNull();
        assertThat(resultado).bodyJson().extractingPath("$.temporada.estado").isEqualTo("ACTIVA");
        assertThat(resultado).bodyJson().extractingPath("$.parametros.empatePorPenales").isEqualTo(true);
        assertThat(resultado).bodyJson().extractingPath("$.clasificados[1].siembra").isEqualTo(2);
        assertThat(resultado).bodyJson().extractingPath("$.llaves[0].id").isNull();
        assertThat(resultado).bodyJson().extractingPath("$.llaves[0].equipoA.siembra").isEqualTo(1);
        assertThat(resultado).bodyJson().extractingPath("$.rondas").isEqualTo(1);
        assertThat(resultado).bodyJson().extractingPath("$.bloqueos[0].codigo").isEqualTo("RF-077");
    }

    @Test
    @DisplayName("DEC-291: POST /grupos/{id}/liguilla sin cuerpo responde 201 con Location y la liguilla guardada")
    void generar() {
        given(servicio.generar(GRUPO)).willReturn(GUARDADA);

        MvcTestResult resultado = post();

        assertThat(resultado).hasStatus(HttpStatus.CREATED)
                .hasHeader(HttpHeaders.LOCATION, BASE + "/" + GRUPO + "/liguilla")
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.fase.id").isEqualTo(FASE.toString());
        assertThat(resultado).bodyJson().extractingPath("$.fase.estado").isEqualTo("EN_JUEGO");
        assertThat(resultado).bodyJson().extractingPath("$.fase.parametrosVersion").isEqualTo(3);
        assertThat(resultado).bodyJson().extractingPath("$.llaves[0].id").isEqualTo(FINAL.toString());
        assertThat(resultado).bodyJson().extractingPath("$.bloqueos").asArray().isEmpty();
    }

    @Test
    @DisplayName("VAL-015: sin el permiso el POST responde 403")
    void sinPermiso() {
        given(servicio.generar(GRUPO)).willThrow(ReglaNegocioException.prohibida("VAL-015", "No tienes permiso."));

        assertThat(post()).hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.codigo").isEqualTo("VAL-015");
    }

    @Test
    @DisplayName("404: un grupo inexistente responde 404 NO_ENCONTRADO")
    void grupoInexistente() {
        given(servicio.generar(GRUPO)).willThrow(new RecursoNoEncontradoException("Grupo " + GRUPO));

        assertThat(post()).hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.codigo")
                .isEqualTo("NO_ENCONTRADO");
    }

    @Test
    @DisplayName("RF-077: la fase regular sin terminar responde 409 con la extensión pendientes")
    void faseRegularSinTerminar() {
        given(servicio.generar(GRUPO)).willThrow(ReglaNegocioException.conflicto("RF-077", "Faltan 2 partidos.")
                .con("pendientes", 2));

        MvcTestResult resultado = post();

        assertThat(resultado).hasStatus(HttpStatus.CONFLICT);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("RF-077");
        assertThat(resultado).bodyJson().extractingPath("$.pendientes").isEqualTo(2);
    }

    @Test
    @DisplayName("VAL-011: un empate en el corte responde 409 con empatesPendientes")
    void empateEnElCorte() {
        given(servicio.generar(GRUPO)).willThrow(ReglaNegocioException.conflicto("VAL-011", "Hay empates.")
                .con("empatesPendientes", List.of(new EmpatePendienteDto(2, List.of(
                        new PartidoDetalleDto.ReferenciaDto(ALFA.id(), "Alfa"),
                        new PartidoDetalleDto.ReferenciaDto(BETA.id(), "Beta"))))));

        MvcTestResult resultado = post();

        assertThat(resultado).hasStatus(HttpStatus.CONFLICT);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("VAL-011");
        assertThat(resultado).bodyJson().extractingPath("$.empatesPendientes[0].posicion").isEqualTo(2);
        assertThat(resultado).bodyJson().extractingPath("$.empatesPendientes[0].equipos[1].nombre")
                .isEqualTo("Beta");
    }

    @Test
    @DisplayName("Un identificador de grupo mal formado responde 400 sin llegar al servicio")
    void idMalFormado() {
        MvcTestResult resultado = mvc.post().uri(BASE + "/no-es-uuid/liguilla")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatus(HttpStatus.BAD_REQUEST);
        Mockito.verifyNoInteractions(servicio);
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/grupos/{id}/liguilla")
    Stream<DynamicTest> seguridadConsultar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, BASE + "/{id}/liguilla", GRUPO)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.consultar(GRUPO)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/grupos/{id}/liguilla")
    Stream<DynamicTest> seguridadGenerar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, BASE + "/{id}/liguilla", GRUPO)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.generar(GRUPO)).willThrow(error))
                .pruebas();
    }
}

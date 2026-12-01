package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.EmpatePendienteDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.FilaTablaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.IndicadoresDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.ParametrosTablaDto;
import mx.tecnm.morelia.siglim.seguridad.ArnesAutorizacionEndpoint;
import mx.tecnm.morelia.siglim.temporadas.CriterioDesempate;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Contrato HTTP de la tabla interna y del sorteo (convenciones de API §6.8) con la cadena de
 * seguridad real.
 *
 * <p>Refs: H-18.1, RF-049, RF-050, RF-055, VAL-011, RN-021
 */
@WebMvcTest(controllers = TablaPosicionesController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import(SeguridadPrueba.class)
class TablaPosicionesControllerTest {

    private static final UUID GRUPO = UUID.fromString("52000000-0000-4000-8000-000000000001");
    private static final ReferenciaDto ALFA = new ReferenciaDto(UUID.fromString("61000000-0000-4000-8000-000000000002"),
            "Alfa");
    private static final ReferenciaDto BETA = new ReferenciaDto(UUID.fromString("61000000-0000-4000-8000-000000000003"),
            "Beta");
    private static final String BASE = "/api/v1/grupos";
    private static final String CUERPO_SORTEO = "{\"equipos\":[\"" + BETA.id() + "\",\"" + ALFA.id() + "\"],"
            + "\"motivo\":\"Sorteo con moneda ante los delegados\"}";

    private static final TablaPosicionesDto TABLA = new TablaPosicionesDto(new ReferenciaDto(GRUPO, "A"),
            new ReferenciaDto(UUID.randomUUID(), "Temporada 2031"), new ReferenciaDto(UUID.randomUUID(), "Libre"),
            new ParametrosTablaDto(2, true, 3, 1, 0, List.of(CriterioDesempate.PUNTOS,
                    CriterioDesempate.ENFRENTAMIENTO_DIRECTO, CriterioDesempate.SORTEO), true),
            List.of(new FilaTablaDto(1, ALFA, 2, 1, 1, 0, 2, 1, 1, 4, 0, CriterioDesempate.ENFRENTAMIENTO_DIRECTO, null,
                            new IndicadoresDto(new BigDecimal("66.7"))),
                    new FilaTablaDto(2, BETA, 2, 1, 1, 0, 2, 1, 1, 4, 1, CriterioDesempate.ENFRENTAMIENTO_DIRECTO, null,
                            new IndicadoresDto(new BigDecimal("66.7")))),
            List.of());

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private TablaPosicionesService servicio;

    private final String autorizacion = "Bearer " + SeguridadPrueba.tokenValido();

    private MvcTestResult post(String cuerpo) {
        return mvc.post().uri(BASE + "/" + GRUPO + "/sorteos").header(HttpHeaders.AUTHORIZATION, autorizacion)
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo).exchange();
    }

    @Test
    @DisplayName("RF-049: GET /grupos/{id}/tabla devuelve filas, parámetros con esDemo e indicadores aparte, sin caché")
    void consultar() {
        given(servicio.consultar(GRUPO)).willReturn(TABLA);

        MvcTestResult resultado = mvc.get().uri(BASE + "/" + GRUPO + "/tabla")
                .header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.parametros.esDemo").isEqualTo(true);
        assertThat(resultado).bodyJson().extractingPath("$.parametros.version").isEqualTo(2);
        assertThat(resultado).bodyJson().extractingPath("$.filas[0].equipo.nombre").isEqualTo("Alfa");
        assertThat(resultado).bodyJson().extractingPath("$.filas[0].dg").isEqualTo(1);
        assertThat(resultado).bodyJson().extractingPath("$.filas[0].definidoPor").isEqualTo("ENFRENTAMIENTO_DIRECTO");
        assertThat(resultado).bodyJson().extractingPath("$.filas[0].indicadores.efectividad").isEqualTo(66.7);
        assertThat(resultado).bodyJson().extractingPath("$.empatesPendientes").asArray().isEmpty();
    }

    @Test
    @DisplayName("DEC-27: POST /grupos/{id}/sorteos responde 201 con la tabla resuelta")
    void registrarSorteo() {
        given(servicio.registrarSorteo(eq(GRUPO), any(RegistrarSorteoRequest.class))).willReturn(TABLA);

        MvcTestResult resultado = post(CUERPO_SORTEO);

        assertThat(resultado).hasStatus(HttpStatus.CREATED)
                .hasHeader(HttpHeaders.LOCATION, BASE + "/" + GRUPO + "/tabla")
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        Mockito.verify(servicio).registrarSorteo(GRUPO, new RegistrarSorteoRequest(List.of(BETA.id(), ALFA.id()),
                "Sorteo con moneda ante los delegados"));
    }

    @Test
    @DisplayName("VAL-011: equipos que no forman un empate pendiente responden 409 con los empates pendientes")
    void sorteoSinEmpate() {
        given(servicio.registrarSorteo(eq(GRUPO), any(RegistrarSorteoRequest.class)))
                .willThrow(ReglaNegocioException.conflicto("VAL-011", "No forman un empate.")
                        .con("empatesPendientes", List.of(new EmpatePendienteDto(1, List.of(ALFA, BETA)))));

        MvcTestResult resultado = post(CUERPO_SORTEO);

        assertThat(resultado).hasStatus(HttpStatus.CONFLICT);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("VAL-011");
        assertThat(resultado).bodyJson().extractingPath("$.empatesPendientes[0].posicion").isEqualTo(1);
    }

    @Test
    @DisplayName("Un identificador de equipo mal formado responde 400 sin llegar al servicio")
    void sorteoMalFormado() {
        MvcTestResult resultado = post("{\"equipos\":[\"no-es-uuid\"],\"motivo\":\"Sorteo con moneda\"}");

        assertThat(resultado).hasStatus(HttpStatus.BAD_REQUEST);
        Mockito.verifyNoInteractions(servicio);
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/grupos/{id}/tabla")
    Stream<DynamicTest> seguridadConsultar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, BASE + "/{id}/tabla", GRUPO)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.consultar(GRUPO)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de POST /api/v1/grupos/{id}/sorteos")
    Stream<DynamicTest> seguridadSorteo() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.POST, BASE + "/{id}/sorteos", GRUPO)
                .cuerpoJson(CUERPO_SORTEO)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.registrarSorteo(eq(GRUPO),
                        any(RegistrarSorteoRequest.class))).willThrow(error))
                .pruebas();
    }
}

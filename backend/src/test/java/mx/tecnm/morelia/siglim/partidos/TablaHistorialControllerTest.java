package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.FilaTablaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.IndicadoresDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.ParametrosTablaDto;
import mx.tecnm.morelia.siglim.seguridad.ArnesAutorizacionEndpoint;
import mx.tecnm.morelia.siglim.temporadas.CriterioDesempate;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Contrato HTTP de la foto de la tabla por jornada (convenciones de API §6.8) con la cadena de
 * seguridad real.
 *
 * <p>Refs: B-16.1, RF-051, VAL-015, VAL-024
 */
@WebMvcTest(controllers = TablaHistorialController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import(SeguridadPrueba.class)
class TablaHistorialControllerTest {

    private static final UUID JORNADA = UUID.fromString("53000000-0000-4000-8000-000000000001");
    private static final UUID GRUPO = UUID.fromString("52000000-0000-4000-8000-000000000001");
    private static final ReferenciaDto ALFA = new ReferenciaDto(UUID.fromString("61000000-0000-4000-8000-000000000002"),
            "Alfa");
    private static final String BASE = "/api/v1/jornadas";
    private static final String BASE_GRUPOS = "/api/v1/grupos";
    private static final String AUTORIZACION = "Bearer " + SeguridadPrueba.tokenValido();

    private static final TablaHistorialDto FOTO = new TablaHistorialDto(
            new TablaHistorialDto.JornadaDto(JORNADA, 3), OffsetDateTime.parse("2026-12-01T10:00:00-06:00"),
            new TablaPosicionesDto(new ReferenciaDto(GRUPO, "A"),
                    new ReferenciaDto(UUID.randomUUID(), "Temporada 2031"),
                    new ReferenciaDto(UUID.randomUUID(), "Libre"),
                    new ParametrosTablaDto(1, true, 3, 1, 0, List.of(CriterioDesempate.PUNTOS), false),
                    List.of(new FilaTablaDto(1, ALFA, 1, 1, 0, 0, 2, 1, 1, 3, 0, null, null,
                            new IndicadoresDto(new BigDecimal("100.0")))),
                    List.of()));

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private TablaHistorialService servicio;

    private MvcTestResult get() {
        return mvc.get().uri(BASE + "/" + JORNADA + "/tabla").header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                .exchange();
    }

    @Test
    @DisplayName("RF-051: GET /jornadas/{id}/tabla devuelve la foto con jornada y fecha, sin caché")
    void consultar() {
        given(servicio.consultar(JORNADA)).willReturn(FOTO);

        MvcTestResult resultado = get();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.jornada.id").isEqualTo(JORNADA.toString());
        assertThat(resultado).bodyJson().extractingPath("$.jornada.numero").isEqualTo(3);
        assertThat(resultado).bodyJson().extractingPath("$.generadaEn").isEqualTo("2026-12-01T10:00:00-06:00");
        assertThat(resultado).bodyJson().extractingPath("$.tabla.filas[0].equipo.nombre").isEqualTo("Alfa");
        assertThat(resultado).bodyJson().extractingPath("$.tabla.parametros.esDemo").isEqualTo(true);
    }

    @Test
    @DisplayName("B-16.2: GET /grupos/{id}/tabla/historial lista las fotos del grupo por jornada, sin caché")
    void listar() {
        given(servicio.listar(GRUPO)).willReturn(List.of(
                new TablaHistorialResumenDto(new TablaHistorialDto.JornadaDto(JORNADA, 1),
                        OffsetDateTime.parse("2026-11-24T18:00:00-06:00")),
                new TablaHistorialResumenDto(new TablaHistorialDto.JornadaDto(JORNADA, 3),
                        OffsetDateTime.parse("2026-12-01T10:00:00-06:00"))));

        MvcTestResult resultado = mvc.get().uri(BASE_GRUPOS + "/" + GRUPO + "/tabla/historial")
                .header(HttpHeaders.AUTHORIZATION, AUTORIZACION).exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$[0].jornada.numero").isEqualTo(1);
        assertThat(resultado).bodyJson().extractingPath("$[0].generadaEn").isEqualTo("2026-11-24T18:00:00-06:00");
        assertThat(resultado).bodyJson().extractingPath("$[1].jornada.numero").isEqualTo(3);
    }

    @Test
    @DisplayName("RF-051: una jornada que todavía no cerró responde 409 con el código")
    void sinFoto() {
        given(servicio.consultar(JORNADA)).willThrow(ReglaNegocioException.conflicto("RF-051",
                "La jornada 3 todavía no ha cerrado."));

        MvcTestResult resultado = get();

        assertThat(resultado).hasStatus(HttpStatus.CONFLICT);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("RF-051");
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/jornadas/{id}/tabla")
    Stream<DynamicTest> seguridadConsultar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, BASE + "/{id}/tabla", JORNADA)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.consultar(JORNADA)).willThrow(error))
                .pruebas();
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/grupos/{id}/tabla/historial")
    Stream<DynamicTest> seguridadListar() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, BASE_GRUPOS + "/{id}/tabla/historial", GRUPO)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.listar(GRUPO)).willThrow(error))
                .pruebas();
    }
}

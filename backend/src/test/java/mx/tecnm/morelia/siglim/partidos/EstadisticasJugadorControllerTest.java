package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.seguridad.ArnesAutorizacionEndpoint;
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
 * Contrato HTTP de las estadísticas de jugador del grupo (convenciones de API §6.8) con la cadena de
 * seguridad real.
 *
 * <p>Refs: B-17.1, RF-054, DEC-272
 */
@WebMvcTest(controllers = EstadisticasJugadorController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import(SeguridadPrueba.class)
class EstadisticasJugadorControllerTest {

    private static final UUID GRUPO = UUID.fromString("52000000-0000-4000-8000-000000000001");
    private static final String RUTA = "/api/v1/grupos/" + GRUPO + "/estadisticas-jugador";
    private static final EstadisticaJugadorDto ANA = new EstadisticaJugadorDto(UUID.randomUUID(), UUID.randomUUID(),
            "Ana Halcón Prueba", new ReferenciaDto(UUID.randomUUID(), "Halcones"), 3, 4, 0, 1, 0);

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private EstadisticasJugadorService servicio;

    private final String autorizacion = "Bearer " + SeguridadPrueba.tokenValido();

    @Test
    @DisplayName("RF-054: sin parámetros pide la página 0 de 20 y responde la envoltura de paginación sin caché")
    void listar() {
        given(servicio.listar(GRUPO, 0, 20)).willReturn(Pagina.de(List.of(ANA), 0, 20, 1));

        MvcTestResult resultado = mvc.get().uri(RUTA).header(HttpHeaders.AUTHORIZATION, autorizacion).exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].jugador").isEqualTo("Ana Halcón Prueba");
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].equipo.nombre").isEqualTo("Halcones");
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].partidos").isEqualTo(3);
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].goles").isEqualTo(4);
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].tarjetasAmarillas").isEqualTo(1);
        assertThat(resultado).bodyJson().extractingPath("$.totalElementos").isEqualTo(1);
    }

    @Test
    @DisplayName("Convenciones §4: pagina y tamano llegan al servicio; un tamaño inválido responde 400 VALIDACION")
    void pagina() {
        given(servicio.listar(GRUPO, 2, 50)).willReturn(Pagina.de(List.of(), 2, 50, 0));
        given(servicio.listar(GRUPO, 0, 0)).willThrow(ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION,
                "La página empieza en 0 y el tamaño va de 1 a 100."));

        assertThat(mvc.get().uri(RUTA + "?pagina=2&tamano=50").header(HttpHeaders.AUTHORIZATION, autorizacion))
                .hasStatusOk();
        MvcTestResult invalido = mvc.get().uri(RUTA + "?tamano=0").header(HttpHeaders.AUTHORIZATION, autorizacion)
                .exchange();

        assertThat(invalido).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(invalido).bodyJson().extractingPath("$.codigo").isEqualTo("VALIDACION");
        Mockito.verify(servicio).listar(GRUPO, 2, 50);
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/grupos/{id}/estadisticas-jugador")
    Stream<DynamicTest> seguridad() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/grupos/{id}/estadisticas-jugador", GRUPO)
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.listar(GRUPO, 0, 20)).willThrow(error))
                .pruebas();
    }
}

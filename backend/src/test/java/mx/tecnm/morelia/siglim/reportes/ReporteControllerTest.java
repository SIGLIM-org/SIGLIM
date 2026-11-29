package mx.tecnm.morelia.siglim.reportes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Contrato HTTP de {@code GET /api/v1/reportes/{rep}} (B-28.1, convenciones de API §6.12) con la cadena
 * de seguridad real: vista JSON, exportación a Excel y PDF según {@code Accept}, y 400, 401, 403, 404 y
 * 422.
 *
 * <p>Refs: B-28.1, RF-091, RF-092, DEC-222
 */
@WebMvcTest(controllers = ReporteController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import(SeguridadPrueba.class)
class ReporteControllerTest {

    private static final String RUTA = "/api/v1/reportes/programacion";
    private static final OffsetDateTime GENERADO = OffsetDateTime.parse("2035-01-07T12:00:00-06:00");

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private ReporteService servicio;

    private final String autorizacion = "Bearer " + SeguridadPrueba.tokenValido();

    private static ReporteDto reporte() {
        Map<String, Object> fila = new LinkedHashMap<>();
        fila.put("inicio", OffsetDateTime.parse("2035-01-07T10:00:00-06:00"));
        fila.put("categoria", "Libre");
        fila.put("local", "Halcones");
        fila.put("visitante", "Toros");
        fila.put("goles", 2);
        return new ReporteDto("REP-001", "Programación", Map.of("canchaId", "c1"),
                List.of(new ReporteDto.ColumnaDto("inicio", "Fecha y hora"),
                        new ReporteDto.ColumnaDto("categoria", "Categoría"),
                        new ReporteDto.ColumnaDto("local", "Local"), new ReporteDto.ColumnaDto("visitante", "Visitante"),
                        new ReporteDto.ColumnaDto("goles", "Goles")),
                List.of(fila), 1, 0, 20, GENERADO);
    }

    private MvcTestResult get(String accept) {
        var peticion = mvc.get().uri(RUTA + "?canchaId=c1&pagina=0").header(HttpHeaders.AUTHORIZATION, autorizacion);
        if (accept != null) {
            peticion.header(HttpHeaders.ACCEPT, accept);
        }
        return peticion.exchange();
    }

    @Test
    @DisplayName("RF-091: sin Accept de archivo responde la vista JSON paginada y no se guarda en caché")
    void vistaJson() {
        given(servicio.consultar(eq("programacion"), anyMap())).willReturn(reporte());

        MvcTestResult resultado = get(null);

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("REP-001");
        assertThat(resultado).bodyJson().extractingPath("$.columnas[0].titulo").isEqualTo("Fecha y hora");
        assertThat(resultado).bodyJson().extractingPath("$.filas[0].local").isEqualTo("Halcones");
        assertThat(resultado).bodyJson().extractingPath("$.totalElementos").isEqualTo(1);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> parametros = ArgumentCaptor.forClass(Map.class);
        Mockito.verify(servicio).consultar(eq("programacion"), parametros.capture());
        assertThat(parametros.getValue()).containsEntry("canchaId", "c1").containsEntry("pagina", "0");
    }

    @Test
    @DisplayName("RF-092: con Accept de Excel exporta un .xlsx como adjunto")
    void excel() {
        given(servicio.exportar(eq("programacion"), anyMap())).willReturn(reporte());

        MvcTestResult resultado = get(ExportadorReportes.TIPO_EXCEL);

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).hasContentType(ExportadorReportes.TIPO_EXCEL);
        assertThat(resultado).hasHeader(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"REP-001_2035-01-07.xlsx\"");
        assertThat(resultado.getResponse().getContentAsByteArray()).startsWith((byte) 'P', (byte) 'K');
        Mockito.verify(servicio, Mockito.never()).consultar(Mockito.any(), Mockito.any());
    }

    @Test
    @DisplayName("RF-092: con Accept application/pdf exporta un PDF como adjunto")
    void pdf() {
        given(servicio.exportar(eq("programacion"), anyMap())).willReturn(reporte());

        MvcTestResult resultado = get(ExportadorReportes.TIPO_PDF);

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).hasContentType(ExportadorReportes.TIPO_PDF);
        assertThat(resultado).hasHeader(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"REP-001_2035-01-07.pdf\"");
        assertThat(new String(resultado.getResponse().getContentAsByteArray(), 0, 5)).isEqualTo("%PDF-");
    }

    @Test
    @DisplayName("DEC-222: un filtro inválido responde 400 con su código")
    void filtroInvalido() {
        given(servicio.consultar(eq("programacion"), anyMap())).willThrow(
                ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION, "El reporte REP-001 no acepta el filtro «x»."));

        MvcTestResult resultado = get(null);

        assertThat(resultado).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo(ErroresTecnicos.VALIDACION);
    }

    @Test
    @DisplayName("DEC-222: un reporte que no existe responde 404")
    void reporteInexistente() {
        given(servicio.consultar(eq("programacion"), anyMap()))
                .willThrow(new RecursoNoEncontradoException("Reporte programacion"));

        assertThat(get(null)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("DEC-224: una exportación de más de 10,000 filas responde 422 aunque se pida PDF")
    void exportacionDemasiadoGrande() {
        given(servicio.exportar(eq("programacion"), anyMap())).willThrow(ReglaNegocioException.noProcesable(
                ErroresTecnicos.VALIDACION, "El reporte pasa de 10000 filas; acota los filtros para exportarlo."));

        MvcTestResult resultado = get(ExportadorReportes.TIPO_PDF);

        assertThat(resultado).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @TestFactory
    @DisplayName("RNF-003: seguridad de GET /api/v1/reportes/{rep}")
    Stream<DynamicTest> seguridad() {
        return ArnesAutorizacionEndpoint.para(mvc)
                .peticion(HttpMethod.GET, "/api/v1/reportes/{rep}", "programacion")
                .dobles(servicio)
                .simularDenegacion(error -> given(servicio.consultar(eq("programacion"), anyMap())).willThrow(error))
                .pruebas();
    }
}

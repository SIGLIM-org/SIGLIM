package mx.tecnm.morelia.siglim.reportes;

import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reportes REP-001 a REP-014 (convenciones de API §6.12). Un solo recurso por reporte: el
 * encabezado {@code Accept} elige el formato. Con {@code application/pdf} o el tipo de Excel se
 * exporta (RF-092); con cualquier otro valor, o sin él, responde la vista JSON paginada (RF-091). Sin
 * reglas de negocio: el permiso, el ámbito y los filtros los valida {@link ReporteService}.
 *
 * <p>Refs: B-28.1, RF-091, RF-092, DEC-243
 */
@RestController
@RequestMapping("/api/v1/reportes")
class ReporteController {

    private final ReporteService servicio;

    ReporteController(ReporteService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/{rep}")
    ResponseEntity<?> reporte(@PathVariable String rep, @RequestParam Map<String, String> parametros,
            @RequestHeader(value = HttpHeaders.ACCEPT, required = false) String accept) {
        String aceptado = accept == null ? "" : accept;
        if (aceptado.contains(ExportadorReportes.TIPO_EXCEL)) {
            ReporteDto reporte = servicio.exportar(rep, parametros);
            return archivo(ExportadorReportes.excel(reporte), ExportadorReportes.TIPO_EXCEL,
                    ExportadorReportes.nombreArchivo(reporte, "xlsx"));
        }
        if (aceptado.contains(ExportadorReportes.TIPO_PDF)) {
            ReporteDto reporte = servicio.exportar(rep, parametros);
            return archivo(ExportadorReportes.pdf(reporte), ExportadorReportes.TIPO_PDF,
                    ExportadorReportes.nombreArchivo(reporte, "pdf"));
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_JSON)
                .body(servicio.consultar(rep, parametros));
    }

    private static ResponseEntity<byte[]> archivo(byte[] contenido, String tipo, String nombre) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(tipo))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(nombre).build().toString())
                .body(contenido);
    }
}

package mx.tecnm.morelia.siglim.partidos;

import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Versiones del resultado oficial y su corrección por resolución (convenciones de API §6.8). Las
 * respuestas llevan {@code Cache-Control: no-store} porque dependen del ámbito de la sesión.
 *
 * <p>Refs: H-28.1, RF-052, RN-024, VAL-010
 */
@RestController
@RequestMapping("/api/v1/partidos/{id}/resultados")
class ResultadosController {

    private final ResultadosService servicio;

    ResultadosController(ResultadosService servicio) {
        this.servicio = servicio;
    }

    /** Versiones del resultado, de la más reciente a la más antigua; solo una es vigente (RF-052). */
    @GetMapping
    ResponseEntity<List<ResultadoVersionDto>> versiones(@PathVariable UUID id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(servicio.versiones(id));
    }

    /**
     * Corrige el resultado por resolución: {@code 201} con las versiones y {@code Location} hacia ellas
     * (la versión no tiene un {@code GET} propio).
     */
    @PostMapping
    ResponseEntity<List<ResultadoVersionDto>> corregir(@PathVariable UUID id,
            @RequestBody CorregirResultadoRequest peticion) {
        List<ResultadoVersionDto> versiones = servicio.corregir(id, peticion);
        return ResponseEntity.created(URI.create("/api/v1/partidos/" + id + "/resultados"))
                .cacheControl(CacheControl.noStore())
                .body(versiones);
    }
}

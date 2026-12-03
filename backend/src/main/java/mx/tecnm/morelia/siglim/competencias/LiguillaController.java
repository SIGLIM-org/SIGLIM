package mx.tecnm.morelia.siglim.competencias;

import java.net.URI;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Liguilla de un grupo (convenciones de API §6.10). Las respuestas llevan {@code Cache-Control: no-store}
 * como la tabla de posiciones: la vista previa cambia con cada resultado oficial y depende del ámbito.
 *
 * <p>Refs: B-25.1, RF-076, RF-077, RF-078, DEC-291, DEC-295
 */
@RestController
@RequestMapping("/api/v1/grupos")
class LiguillaController {

    private final LiguillaService servicio;

    LiguillaController(LiguillaService servicio) {
        this.servicio = servicio;
    }

    /** La liguilla guardada o la vista previa con lo que impide generarla. */
    @GetMapping("/{id}/liguilla")
    ResponseEntity<LiguillaDto> consultar(@PathVariable UUID id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(servicio.consultar(id));
    }

    /** Clasifica y genera todas las llaves en un paso (DEC-291); sin cuerpo. */
    @PostMapping("/{id}/liguilla")
    ResponseEntity<LiguillaDto> generar(@PathVariable UUID id) {
        return ResponseEntity.created(URI.create("/api/v1/grupos/" + id + "/liguilla"))
                .cacheControl(CacheControl.noStore())
                .body(servicio.generar(id));
    }
}

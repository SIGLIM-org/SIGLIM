package mx.tecnm.morelia.siglim.partidos;

import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Foto de la tabla de posiciones al cerrar una jornada (convenciones de API §6.8, RF-051). Responde
 * {@code Cache-Control: no-store}: depende del ámbito de la sesión.
 *
 * <p>Refs: B-16.1, B-16.2, RF-051, VAL-024
 */
@RestController
@RequestMapping("/api/v1")
class TablaHistorialController {

    private final TablaHistorialService servicio;

    TablaHistorialController(TablaHistorialService servicio) {
        this.servicio = servicio;
    }

    /** Tabla guardada al cerrar la jornada. */
    @GetMapping("/jornadas/{id}/tabla")
    ResponseEntity<TablaHistorialDto> consultar(@PathVariable UUID id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(servicio.consultar(id));
    }

    /** Jornadas del grupo que ya tienen su tabla guardada, para elegir la jornada en F-29. */
    @GetMapping("/grupos/{id}/tabla/historial")
    ResponseEntity<List<TablaHistorialResumenDto>> listar(@PathVariable UUID id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(servicio.listar(id));
    }
}

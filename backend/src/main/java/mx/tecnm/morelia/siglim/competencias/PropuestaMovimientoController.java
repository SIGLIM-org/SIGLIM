package mx.tecnm.morelia.siglim.competencias;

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
 * Propuesta de ascensos y descensos (convenciones de API §6.10). Las respuestas llevan
 * {@code Cache-Control: no-store}: la propuesta cambia de estado y depende del permiso.
 *
 * <p>Refs: B-24.1, RF-069 a RF-075, DEC-312 a DEC-316
 */
@RestController
@RequestMapping("/api/v1")
class PropuestaMovimientoController {

    private final PropuestaMovimientoService servicio;

    PropuestaMovimientoController(PropuestaMovimientoService servicio) {
        this.servicio = servicio;
    }

    /** Propuestas de la temporada, de la más reciente a la más antigua, sin paginar. */
    @GetMapping("/temporadas/{id}/propuestas-movimiento")
    ResponseEntity<List<PropuestaMovimientoDto>> listar(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.listar(id));
    }

    /** Calcula y guarda la propuesta con la tabla final y las reglas vigentes; sin cuerpo. */
    @PostMapping("/temporadas/{id}/propuestas-movimiento")
    ResponseEntity<PropuestaMovimientoDto> generar(@PathVariable UUID id) {
        PropuestaMovimientoDto propuesta = servicio.generar(id);
        return ResponseEntity.created(URI.create("/api/v1/propuestas-movimiento/" + propuesta.id()))
                .cacheControl(CacheControl.noStore())
                .body(propuesta);
    }

    /** Una propuesta con su detalle. */
    @GetMapping("/propuestas-movimiento/{id}")
    ResponseEntity<PropuestaMovimientoDto> consultar(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.consultar(id));
    }

    /** Valida u observa la propuesta con motivo. */
    @PostMapping("/propuestas-movimiento/{id}/resolucion")
    ResponseEntity<PropuestaMovimientoDto> resolver(@PathVariable UUID id,
            @RequestBody(required = false) ResolverPropuestaMovimientoRequest peticion) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.resolver(id, peticion));
    }
}

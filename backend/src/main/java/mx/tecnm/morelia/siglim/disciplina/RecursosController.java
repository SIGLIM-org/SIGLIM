package mx.tecnm.morelia.siglim.disciplina;

import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Recursos de inconformidad (convenciones de API §5.1 y §6.9). Sin reglas de negocio: permisos, estados y
 * plazo los valida {@link RecursosService} y, en última instancia, el trigger {@code tg_recursos_expediente}.
 *
 * <p>Refs: B-21.1, RF-067
 */
@RestController
@RequestMapping("/api/v1")
class RecursosController {

    private final RecursosService servicio;

    RecursosController(RecursosService servicio) {
        this.servicio = servicio;
    }

    /**
     * Interpone un recurso contra la resolución del expediente: {@code RESUELTO → EN_RECURSO}. {@code 201} con
     * el recurso, sin {@code Location} mientras el recurso no tenga un {@code GET} propio.
     */
    @PostMapping("/expedientes/{id}/recursos")
    ResponseEntity<RecursoDto> interponer(@PathVariable UUID id, @RequestBody InterponerRecursoRequest peticion) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(servicio.interponer(id, peticion));
    }

    /** Resuelve el recurso en segunda instancia: expediente {@code EN_RECURSO → CERRADO}. {@code 200}. */
    @PostMapping("/recursos/{id}/resolucion")
    ResponseEntity<RecursoDto> resolver(@PathVariable UUID id, @RequestBody ResolverRecursoRequest peticion) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.resolver(id, peticion));
    }
}

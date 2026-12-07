package mx.tecnm.morelia.siglim.partidos;

import java.net.URI;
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
 * Tabla de posiciones interna y sorteo de desempate (convenciones de API §6.8). Las respuestas llevan
 * {@code Cache-Control: no-store}: dependen del ámbito de la sesión y cambian con cada resultado
 * oficial.
 *
 * <p>Refs: H-18.1, RF-049, RF-050, RF-053, RF-055
 */
@RestController
@RequestMapping("/api/v1/grupos")
class TablaPosicionesController {

    private final TablaPosicionesService servicio;

    TablaPosicionesController(TablaPosicionesService servicio) {
        this.servicio = servicio;
    }

    /** Tabla calculada con {@code calcular_tabla()} y la versión de parámetros usada. */
    @GetMapping("/{id}/tabla")
    ResponseEntity<TablaPosicionesDto> consultar(@PathVariable UUID id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(servicio.consultar(id));
    }

    /** Registra el sorteo de un empate persistente; responde la tabla que ya lo aplica (DEC-27). */
    @PostMapping("/{id}/sorteos")
    ResponseEntity<TablaPosicionesDto> registrarSorteo(@PathVariable UUID id,
            @RequestBody RegistrarSorteoRequest peticion) {
        return ResponseEntity.created(URI.create("/api/v1/grupos/" + id + "/tabla"))
                .cacheControl(CacheControl.noStore())
                .body(servicio.registrarSorteo(id, peticion));
    }
}

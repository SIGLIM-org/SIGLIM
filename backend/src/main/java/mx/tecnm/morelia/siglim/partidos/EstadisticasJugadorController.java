package mx.tecnm.morelia.siglim.partidos;

import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Estadísticas de jugador del grupo (convenciones de API §6.8). {@code Cache-Control: no-store}: dependen
 * del ámbito de la sesión y cambian con cada cédula aprobada.
 *
 * <p>Refs: B-17.1, RF-054, DEC-272
 */
@RestController
@RequestMapping("/api/v1/grupos")
class EstadisticasJugadorController {

    private final EstadisticasJugadorService servicio;

    EstadisticasJugadorController(EstadisticasJugadorService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/{id}/estadisticas-jugador")
    ResponseEntity<Pagina<EstadisticaJugadorDto>> listar(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamano) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.listar(id, pagina, tamano));
    }
}

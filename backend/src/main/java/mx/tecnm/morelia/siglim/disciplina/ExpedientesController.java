package mx.tecnm.morelia.siglim.disciplina;

import java.net.URI;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Expedientes disciplinarios y sanciones (convenciones de API §6.9, F-30, F-31). Sin reglas de negocio:
 * permisos, estados, catálogo y vigencia los valida {@link ExpedientesService} y, en última instancia, los
 * triggers.
 *
 * <p>Refs: H-27.2, B-20.1, RF-066, RF-068, RF-057, RF-058, RF-062, RF-063, RF-064, RF-065, VAL-012, VAL-013
 */
@RestController
@RequestMapping("/api/v1")
class ExpedientesController {

    private final ExpedientesService servicio;

    ExpedientesController(ExpedientesService servicio) {
        this.servicio = servicio;
    }

    /** Bandeja de expedientes del ámbito de la sesión; un {@code estado} que no existe responde {@code 400}. */
    @GetMapping("/expedientes")
    ResponseEntity<Pagina<ExpedienteResumenDto>> listar(@RequestParam(required = false) EstadoExpediente estado,
            @RequestParam(required = false) UUID temporadaId,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamano) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(servicio.listar(new FiltroExpedientes(estado, temporadaId, pagina, tamano)));
    }

    /** Expediente con incidencia, involucrados, resoluciones y acciones. */
    @GetMapping("/expedientes/{id}")
    ResponseEntity<ExpedienteDto> consultar(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.consultar(id));
    }

    /** Expediente manual {@code ABIERTO}; {@code 201} con {@code Location}. */
    @PostMapping("/expedientes")
    ResponseEntity<ExpedienteDto> abrirManual(@RequestBody CrearExpedienteRequest peticion) {
        ExpedienteDto expediente = servicio.abrirManual(peticion);
        return ResponseEntity.created(URI.create("/api/v1/expedientes/" + expediente.id()))
                .cacheControl(CacheControl.noStore())
                .body(expediente);
    }

    /** Inicia la revisión: {@code ABIERTO → EN_REVISION}. Sin cuerpo. */
    @PostMapping("/expedientes/{id}/revision")
    ResponseEntity<ExpedienteDto> iniciarRevision(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.iniciarRevision(id));
    }

    /**
     * Resuelve el expediente: {@code EN_REVISION → RESUELTO} con la resolución y sus sanciones. {@code 201}
     * con el expediente y {@code Location} hacia él: la resolución no tiene un {@code GET} propio.
     */
    @PostMapping("/expedientes/{id}/resoluciones")
    ResponseEntity<ExpedienteDto> resolver(@PathVariable UUID id, @RequestBody ResolverExpedienteRequest peticion) {
        return ResponseEntity.created(URI.create("/api/v1/expedientes/" + id))
                .cacheControl(CacheControl.noStore())
                .body(servicio.resolver(id, peticion));
    }

    /**
     * Sanciones del ámbito de la sesión; {@code vigente=true} da la lista de castigados (RF-066). La categoría y
     * el club filtran por el contexto de la sanción.
     */
    @GetMapping("/sanciones")
    ResponseEntity<Pagina<SancionDto>> listarSanciones(@RequestParam(required = false) Boolean vigente,
            @RequestParam(required = false) SujetoSancion sujeto,
            @RequestParam(required = false) UUID temporadaId,
            @RequestParam(required = false) Boolean publicada,
            @RequestParam(required = false) UUID categoriaId,
            @RequestParam(required = false) UUID clubId,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamano) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(servicio.listarSanciones(new FiltroSanciones(vigente, sujeto, temporadaId, publicada, categoriaId,
                        clubId, pagina, tamano)));
    }

    /** Autoriza la difusión de la sanción en el portal (RF-068). Sin cuerpo; {@code 200} con la sanción. */
    @PostMapping("/sanciones/{id}/publicacion")
    ResponseEntity<SancionDto> publicarSancion(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.publicarSancion(id));
    }
}

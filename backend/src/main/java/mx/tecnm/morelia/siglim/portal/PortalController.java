package mx.tecnm.morelia.siglim.portal;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Portal público de solo lectura (convenciones de API §8): solo {@code GET}, sin sesión y sin datos
 * personales. La cadena de seguridad del portal ignora el token (DEC-246) y rechaza cualquier otro
 * método con {@code 405}.
 *
 * <p>Toda respuesta correcta lleva {@code Cache-Control: public, max-age=60} <b>[PROPUESTA]</b>
 * (DEC-251, RNF-002): el portal no es en tiempo real y no hay caché en el servidor. Los errores llevan
 * {@code no-store} desde el manejador global. Fechas en {@code AAAA-MM-DD}; un valor o un UUID mal
 * formado responde {@code 400 VALIDACION}.
 *
 * <p>Refs: H-19.1, B-26.1, RF-056, RF-082 a RF-089, RNF-002, DEC-246 a DEC-251, DEC-276 a DEC-279, ADR-0014
 */
@RestController
@RequestMapping("/api/v1/publico")
class PortalController {

    /** [PROPUESTA] DEC-251: tiempo que el navegador o un proxy pueden guardar una respuesta. */
    static final Duration VIGENCIA_CACHE = Duration.ofSeconds(60);

    private final PortalService servicio;

    PortalController(PortalService servicio) {
        this.servicio = servicio;
    }

    /** Temporada vigente con sus categorías y grupos (RF-089, DEC-247). */
    @GetMapping("/temporada")
    ResponseEntity<TemporadaPublicaDto> temporada() {
        return publica(servicio.temporada());
    }

    /** Programación publicada (RF-082, RF-089, DEC-248). */
    @GetMapping("/programacion")
    ResponseEntity<ProgramacionPublicaDto> programacion(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) UUID categoriaId,
            @RequestParam(required = false) UUID grupoId,
            @RequestParam(required = false) UUID equipoId) {
        return publica(servicio.programacion(desde, hasta, categoriaId, grupoId, equipoId));
    }

    /** Resultados oficiales vigentes (RF-083, RF-089, DEC-249). */
    @GetMapping("/resultados")
    ResponseEntity<ResultadosPublicosDto> resultados(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) UUID categoriaId,
            @RequestParam(required = false) UUID grupoId,
            @RequestParam(required = false) UUID equipoId) {
        return publica(servicio.resultados(desde, hasta, categoriaId, grupoId, equipoId));
    }

    /** Tabla de posiciones de un grupo publicado (RF-084, DEC-250). */
    @GetMapping("/grupos/{id}/tabla")
    ResponseEntity<TablaPublicaDto> tabla(@PathVariable UUID id) {
        return publica(servicio.tabla(id));
    }

    /** Estadísticas de jugador del grupo publicado, solo con consentimiento de difusión (RF-145, DEC-273). */
    @GetMapping("/grupos/{id}/estadisticas-jugador")
    ResponseEntity<EstadisticasJugadorPublicasDto> estadisticasJugador(@PathVariable UUID id) {
        return publica(servicio.estadisticasJugador(id));
    }

    /** Calendario de un grupo por jornada publicada (RF-085, DEC-276); sin {@code grupoId}, 400. */
    @GetMapping("/calendario")
    ResponseEntity<CalendarioPublicoDto> calendario(@RequestParam(required = false) UUID grupoId) {
        return publica(servicio.calendario(grupoId));
    }

    /** Comunicados publicados, paginados (RF-086, DEC-277). */
    @GetMapping("/comunicados")
    ResponseEntity<Pagina<ComunicadoResumenDto>> comunicados(
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + PortalService.TAMANO_COMUNICADOS) int tamano) {
        return publica(servicio.comunicados(pagina, tamano));
    }

    /** Un comunicado publicado (RF-086, DEC-277). */
    @GetMapping("/comunicados/{id}")
    ResponseEntity<ComunicadoPublicoDto> comunicado(@PathVariable UUID id) {
        return publica(servicio.comunicado(id));
    }

    /** Sanciones vigentes publicadas (RF-087, DEC-278). */
    @GetMapping("/sanciones")
    ResponseEntity<List<SancionPublicaDto>> sanciones(
            @RequestParam(required = false) UUID categoriaId,
            @RequestParam(required = false) UUID equipoId) {
        return publica(servicio.sanciones(categoriaId, equipoId));
    }

    /** Equipos de la temporada publicada (RF-088, DEC-279). */
    @GetMapping("/equipos")
    ResponseEntity<List<EquipoPublicoDto>> equipos(
            @RequestParam(required = false) UUID categoriaId,
            @RequestParam(required = false) UUID grupoId) {
        return publica(servicio.equipos(categoriaId, grupoId));
    }

    private static <T> ResponseEntity<T> publica(T cuerpo) {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(VIGENCIA_CACHE).cachePublic()).body(cuerpo);
    }
}

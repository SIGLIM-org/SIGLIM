package mx.tecnm.morelia.siglim.disciplina;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.EnlaceTemporal;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Evidencias de un expediente (convenciones de API §6.9 y §7). Sin reglas de negocio: el archivo
 * llega como bytes a {@link EvidenciasExpedienteService}, que autoriza, valida y lo sube a S3.
 *
 * <ul>
 *   <li>El archivo es opcional aquí ({@code required = false}): el servicio lo exige <b>después</b>
 *       del permiso (como DEC-91).</li>
 *   <li>Un archivo mayor que {@code spring.servlet.multipart.max-file-size} no llega aquí: Spring lo
 *       rechaza al leer la petición y el manejador global responde {@code 413 ARCHIVO_DEMASIADO_GRANDE}.
 *       El nombre del archivo y su {@code Content-Type} declarado se ignoran.</li>
 *   <li>La carga responde {@code 201} sin {@code Location}: la evidencia no tiene {@code GET} propio.
 *       Todas las respuestas llevan {@code Cache-Control: no-store}: el enlace es una URL prefirmada
 *       (RNF-018).</li>
 * </ul>
 *
 * <p>Refs: B-18.1, RF-059, RNF-018
 */
@RestController
@RequestMapping("/api/v1/expedientes/{id}/evidencias")
class EvidenciaExpedienteController {

    private final EvidenciasExpedienteService servicio;

    EvidenciaExpedienteController(EvidenciasExpedienteService servicio) {
        this.servicio = servicio;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<EvidenciaDto> cargar(@PathVariable UUID id,
            @RequestPart(name = "archivo", required = false) MultipartFile archivo) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(servicio.cargar(id, bytes(archivo)));
    }

    @GetMapping
    ResponseEntity<List<EvidenciaDto>> listar(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.listar(id));
    }

    @GetMapping("/{evidenciaId}/enlace")
    ResponseEntity<EnlaceTemporal> enlace(@PathVariable UUID id, @PathVariable UUID evidenciaId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.enlace(id, evidenciaId));
    }

    /** Bytes del archivo, o {@code null} si no vino la parte (el servicio responde 400 tras el permiso). */
    private static byte[] bytes(MultipartFile archivo) {
        if (archivo == null) {
            return null;
        }
        try {
            return archivo.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer el archivo de la petición", e);
        }
    }
}

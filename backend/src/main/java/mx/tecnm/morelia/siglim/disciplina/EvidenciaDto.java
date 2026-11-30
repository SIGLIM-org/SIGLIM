package mx.tecnm.morelia.siglim.disciplina;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Evidencia de un expediente disciplinario (RF-059). Nunca lleva {@code s3Bucket}, {@code s3Clave},
 * la {@code url} guardada ni el {@code sha256}: el archivo se lee con
 * {@code GET /expedientes/{id}/evidencias/{evidenciaId}/enlace} (RNF-018, ADR-0013).
 *
 * <p>Refs: B-18.1, RF-059, RNF-018
 *
 * @param tipoMime    MIME detectado por la firma binaria, no el que declaró el cliente
 * @param tamanoBytes tamaño del archivo
 * @param cargadoPor  perfil que la cargó, con {@code perfiles.nombre_mostrado} (el nombre es
 *                    {@code null} si RLS no muestra ese perfil)
 * @param cargadoEn   fecha y hora de carga en la zona de negocio
 */
public record EvidenciaDto(
        UUID id,
        UUID expedienteId,
        String tipoMime,
        int tamanoBytes,
        PerfilDto cargadoPor,
        OffsetDateTime cargadoEn) {

    /** Perfil con su nombre para mostrar. */
    public record PerfilDto(UUID id, String nombre) {
    }
}

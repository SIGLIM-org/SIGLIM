package mx.tecnm.morelia.siglim.partidos;

import java.time.OffsetDateTime;
import java.util.UUID;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;

/**
 * Una versión del resultado oficial de un partido (RF-052, RN-024). Solo una es {@code vigente}: la que
 * cuenta para la tabla (RN-022); las anteriores se conservan.
 *
 * <p>Refs: H-28.1, RF-048, RF-052, RN-024
 *
 * @param cedulaId      la cédula aprobada si {@code origen = CEDULA}; si no, {@code null}
 * @param resolucion    la resolución que ordenó la versión si {@code origen = RESOLUCION}; si no, {@code null}
 * @param registradoPor cuenta que la registró; {@code null} si la registró el sistema
 */
public record ResultadoVersionDto(
        UUID id,
        int version,
        boolean vigente,
        int golesLocal,
        int golesVisitante,
        Integer penalesLocal,
        Integer penalesVisitante,
        boolean porDefault,
        OrigenResultado origen,
        UUID cedulaId,
        ResolucionDto resolucion,
        String motivo,
        OffsetDateTime registradoEn,
        ReferenciaDto registradoPor) {

    /** Copia con el folio del expediente de la resolución, que da {@code disciplina}. */
    ResultadoVersionDto conFolio(String folio) {
        return new ResultadoVersionDto(id, version, vigente, golesLocal, golesVisitante, penalesLocal,
                penalesVisitante, porDefault, origen, cedulaId, new ResolucionDto(resolucion.id(), folio), motivo,
                registradoEn, registradoPor);
    }

    /**
     * @param folio folio del expediente; {@code null} si la sesión no ve el expediente
     */
    public record ResolucionDto(UUID id, String folio) {
    }
}

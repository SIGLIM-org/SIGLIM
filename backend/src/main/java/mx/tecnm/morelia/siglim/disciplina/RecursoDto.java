package mx.tecnm.morelia.siglim.disciplina;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.UUID;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.FolioDto;

/**
 * Recurso de inconformidad contra la resolución de primera instancia de un expediente (RF-067).
 *
 * <p>Refs: B-21.1, RF-067, PEN-041
 *
 * @param expediente          expediente con su folio
 * @param resolucionId        resolución impugnada (primera instancia)
 * @param club                club que interpuso
 * @param motivo              argumentos del club
 * @param interpuestoEn       fecha y hora de interposición
 * @param plazo               plazo con el que se admitió: días hábiles, último día y si es «No oficial»
 * @param resolucionFinalId   resolución del Presidente en segunda instancia; se omite mientras no se resuelve
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RecursoDto(
        UUID id,
        FolioDto expediente,
        UUID resolucionId,
        ReferenciaDto club,
        String motivo,
        EstadoRecurso estado,
        OffsetDateTime interpuestoEn,
        PlazoRecurso plazo,
        UUID resolucionFinalId) {
}

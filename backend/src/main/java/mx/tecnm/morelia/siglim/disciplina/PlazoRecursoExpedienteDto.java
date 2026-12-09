package mx.tecnm.morelia.siglim.disciplina;

import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.FolioDto;

/**
 * Plazo para recurrir la resolución de un expediente {@code RESUELTO}, visto por quien puede interponer
 * (UI-017): el plazo, cuánto le queda y por qué clubes puede interponer la sesión (RF-067).
 *
 * <p>Refs: B-21.2, RF-067, UI-017, PEN-041
 *
 * @param expediente            expediente con su folio
 * @param resolucionId          resolución de primera instancia que se impugnaría
 * @param plazo                 días hábiles, último día y si es «No oficial»
 * @param diasHabilesRestantes  días hábiles que quedan contando hoy si es hábil; {@code 0} si venció
 * @param vencido               si hoy ya pasó el último día del plazo
 * @param clubes                clubes que son parte del expediente y por los que la sesión puede interponer
 */
public record PlazoRecursoExpedienteDto(FolioDto expediente, UUID resolucionId, PlazoRecurso plazo,
                                        int diasHabilesRestantes, boolean vencido, List<ReferenciaDto> clubes) {
}

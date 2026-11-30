package mx.tecnm.morelia.siglim.disciplina;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Fila de la bandeja de expedientes (F-30): folio, origen, estado, apertura, la incidencia y el partido
 * de origen y sus involucrados (RF-057, RF-058).
 *
 * <p>Refs: H-27.2, RF-057, RF-058, UI-015
 *
 * @param incidencia tipo y minuto de la incidencia; {@code null} en un expediente manual
 * @param partido    partido de la cédula; {@code null} en un expediente manual
 */
public record ExpedienteResumenDto(UUID id, String folio, OrigenExpediente origen, EstadoExpediente estado,
                                   OffsetDateTime abiertoEn, ReferenciaDto temporada,
                                   ExpedienteDto.IncidenciaResumenDto incidencia, ExpedienteDto.PartidoDto partido,
                                   List<ExpedienteDto.InvolucradoDto> involucrados) {
}

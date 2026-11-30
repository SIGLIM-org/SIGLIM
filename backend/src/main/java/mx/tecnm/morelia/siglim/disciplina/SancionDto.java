package mx.tecnm.morelia.siglim.disciplina;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Sanción de una resolución, con su vigencia (RF-063). Solo uno de {@code persona}, {@code equipo} y
 * {@code club} viene lleno, según el {@code sujeto}. Sin CURP ni datos de contacto (RNF-012).
 *
 * <p>Refs: H-27.2, RF-062, RF-063, RF-064
 *
 * @param partidos          partidos de suspensión ({@code SUSPENSION_PARTIDOS}); la vigencia es por partidos
 * @param partidosCumplidos partidos ya cumplidos de la suspensión
 * @param vigenteHasta      fin de la vigencia por fechas; {@code null} si es por partidos o indefinida
 * @param expediente        expediente de la resolución, con su folio
 * @param articulo          artículo de la resolución (número y descripción)
 */
public record SancionDto(UUID id, TipoSancion tipo, SujetoSancion sujeto, EfectoSancion efecto,
                         ReferenciaDto persona, ReferenciaDto equipo, ReferenciaDto club,
                         Integer partidos, int partidosCumplidos, Integer puntos, BigDecimal monto,
                         LocalDate vigenteDesde, LocalDate vigenteHasta, EstadoSancion estado,
                         ExpedienteDto.FolioDto expediente, ExpedienteDto.ArticuloCitadoDto articulo) {
}

package mx.tecnm.morelia.siglim.disciplina;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Sanción de una resolución, con su vigencia (RF-063). Solo uno de {@code persona}, {@code equipo} y
 * {@code club} viene lleno, según el {@code sujeto}. Sin CURP ni datos de contacto (RNF-012).
 *
 * <p>Refs: H-27.2, B-20.1, RF-062, RF-063, RF-064, RF-066, RF-068
 *
 * @param partidos          partidos de suspensión ({@code SUSPENSION_PARTIDOS}); la vigencia es por partidos
 * @param partidosCumplidos partidos ya cumplidos de la suspensión
 * @param vigenteHasta      fin de la vigencia por fechas; {@code null} si es por partidos o indefinida
 * @param expediente        expediente de la resolución, con su folio
 * @param articulo          artículo de la resolución (número y descripción)
 * @param publicadaEn       cuándo se autorizó su difusión en el portal (RF-068); {@code null} si no está publicada
 * @param contexto          equipo, club y categoría del sujeto, con la regla de {@code v_publica_sanciones}
 *                          (DEC-278, DEC-288)
 * @param acciones          lo que la sesión puede hacer con la sanción: {@link AccionSancion#PUBLICAR} solo si
 *                          está {@code VIGENTE}, sin publicar y la sesión tiene {@code disciplina.sancion:PUBLICAR}
 */
public record SancionDto(UUID id, TipoSancion tipo, SujetoSancion sujeto, EfectoSancion efecto,
                         ReferenciaDto persona, ReferenciaDto equipo, ReferenciaDto club,
                         Integer partidos, int partidosCumplidos, Integer puntos, BigDecimal monto,
                         LocalDate vigenteDesde, LocalDate vigenteHasta, EstadoSancion estado,
                         ExpedienteDto.FolioDto expediente, ExpedienteDto.ArticuloCitadoDto articulo,
                         OffsetDateTime publicadaEn, ContextoDto contexto, List<AccionSancion> acciones) {

    /**
     * Dónde cae la sanción, para filtrar la lista de castigados por categoría y club (UI-016). De un jugador:
     * el equipo de su registro en la temporada de la sanción (el vigente o, si no hay, el más reciente), su
     * club y su categoría; de un equipo: ese equipo, su club y su categoría; de un club: solo el club. Cada
     * parte es {@code null} si no aplica o la sesión no la ve.
     *
     * @param categoria categoría del catálogo ({@code categorias}), no la de la temporada
     */
    public record ContextoDto(ReferenciaDto equipo, ReferenciaDto club, ReferenciaDto categoria) {
    }

    /** La misma sanción con las acciones de la sesión. */
    SancionDto conAcciones(List<AccionSancion> nuevas) {
        return new SancionDto(id, tipo, sujeto, efecto, persona, equipo, club, partidos, partidosCumplidos, puntos,
                monto, vigenteDesde, vigenteHasta, estado, expediente, articulo, publicadaEn, contexto,
                List.copyOf(nuevas));
    }
}

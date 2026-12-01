package mx.tecnm.morelia.siglim.arbitraje;

import java.time.OffsetDateTime;
import java.util.UUID;
import mx.tecnm.morelia.siglim.arbitraje.ArbitroDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.arbitraje.DesignacionDto.ArbitroDesignadoDto;
import mx.tecnm.morelia.siglim.programacion.EstadoJornada;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;

/**
 * Elemento del historial de designaciones ({@code GET /api/v1/arbitros/{id}/designaciones} y
 * {@code GET /api/v1/partidos/{id}/designaciones}, DEC-260 a DEC-262): una designación vigente o sin
 * vigencia con el árbitro y el partido. Todos los campos se serializan, también los {@code null}.
 *
 * <p>No lleva CURP, datos de contacto, quién designó ni una fecha de término: la tabla no la guarda y
 * la sustitución se ve por la designación siguiente y su motivo (DEC-262 <b>[PROPUESTA]</b>).
 *
 * <p>Refs: B-10.1, RF-024, RN-005, DEC-78, DEC-262
 *
 * @param id           designación
 * @param funcion      central o asistente
 * @param vigente      si sigue vigente
 * @param automatica   verdadero si la hizo la asignación automática (DEC-182)
 * @param designadoEn  fecha y hora de la designación, en la zona de negocio
 * @param motivoCambio motivo del retiro o la sustitución; {@code null} si sigue vigente
 * @param arbitro      árbitro con su club; el nombre va {@code null} si la política de personas no deja
 *                     verlo (DEC-78)
 * @param partido      partido de la designación, en cualquier estado
 */
public record HistorialDesignacionDto(
        UUID id,
        FuncionArbitral funcion,
        boolean vigente,
        boolean automatica,
        OffsetDateTime designadoEn,
        String motivoCambio,
        ArbitroDesignadoDto arbitro,
        PartidoDto partido) {

    /** Partido con sus referencias, en la zona de negocio. */
    public record PartidoDto(UUID id, OffsetDateTime inicio, EstadoPartido estado, ReferenciaDto cancha,
                             ReferenciaDto equipoLocal, ReferenciaDto equipoVisitante, ReferenciaDto categoria,
                             ReferenciaDto grupo, JornadaDto jornada) {
    }

    /** Jornada del partido con su estado de publicación. */
    public record JornadaDto(UUID id, int numero, EstadoJornada estadoPublicacion) {
    }
}

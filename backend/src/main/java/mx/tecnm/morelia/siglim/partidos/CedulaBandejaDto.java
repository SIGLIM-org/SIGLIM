package mx.tecnm.morelia.siglim.partidos;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.partidos.CedulaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;

/**
 * Fila de la bandeja de cédulas {@code GET /cedulas} (DEC-222): el partido, el marcador y el plazo,
 * sin alineaciones, eventos ni incidencias. Las fechas van en {@code America/Mexico_City}.
 *
 * <p>Refs: H-17.1, RF-123, RF-124, DEC-222, DEC-224
 *
 * @param plazoVencido {@code true} si el plazo del árbitro ya venció, aunque la tarea programada no lo
 *                     haya marcado todavía (DEC-224)
 * @param capturista   perfil que abrió la cédula; el nombre va {@code null} si la sesión no puede verlo
 * @param acciones     lo que la sesión puede hacer ahora con la cédula
 */
public record CedulaBandejaDto(
        UUID id,
        EstadoCedula estado,
        PartidoResumen partido,
        Marcador marcador,
        OffsetDateTime enviadaEn,
        OffsetDateTime plazoVenceEn,
        boolean plazoVencido,
        ReferenciaDto capturista,
        List<AccionCedula> acciones) {

    /** Partido de la cédula con sus referencias. */
    public record PartidoResumen(UUID id, OffsetDateTime inicio, EstadoPartido estado, ReferenciaDto cancha,
                                 ReferenciaDto categoria, ReferenciaDto grupo, Jornada jornada,
                                 ReferenciaDto equipoLocal, ReferenciaDto equipoVisitante) {
    }

    /** Jornada del partido. */
    public record Jornada(UUID id, int numero) {
    }

    /** Marcador capturado; {@code porDefault} si es el de un equipo no presentado (RF-126). */
    public record Marcador(Integer golesLocal, Integer golesVisitante, Integer penalesLocal, Integer penalesVisitante,
                           boolean porDefault) {
    }
}

package mx.tecnm.morelia.siglim.disciplina;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Detalle del expediente (F-30, F-31): incidencia, partido e involucrados de origen, resoluciones con sus
 * sanciones y las acciones de la sesión (RF-057, RF-058, RF-062, RF-063).
 *
 * <p>Refs: H-27.2, RF-057, RF-058, RF-062, RF-063, RF-065, UI-015
 *
 * @param incidencia   incidencia de la cédula; {@code null} en un expediente manual
 * @param partido      partido de la cédula; {@code null} en un expediente manual
 * @param resoluciones resoluciones inmutables, de la más antigua a la más reciente (RF-065)
 * @param acciones     lo que la sesión puede hacer en el estado actual
 */
public record ExpedienteDto(UUID id, String folio, OrigenExpediente origen, EstadoExpediente estado,
                            String descripcion, OffsetDateTime abiertoEn, ReferenciaDto temporada,
                            IncidenciaDto incidencia, PartidoDto partido, List<InvolucradoDto> involucrados,
                            List<ResolucionDto> resoluciones, List<AccionExpediente> acciones) {

    /** Tipo de incidencia del catálogo (RF-128). */
    public record TipoIncidenciaDto(long id, String codigo, String nombre) {
    }

    /** Incidencia de origen como se capturó en la cédula (RF-026). */
    public record IncidenciaDto(UUID id, UUID cedulaId, TipoIncidenciaDto tipo, Integer minuto, String descripcion) {
    }

    /** Incidencia en la bandeja: solo tipo y minuto. */
    public record IncidenciaResumenDto(TipoIncidenciaDto tipo, Integer minuto) {
    }

    /** Partido de la cédula de origen. */
    public record PartidoDto(UUID id, OffsetDateTime inicio, ReferenciaDto local, ReferenciaDto visitante) {
    }

    /**
     * Persona o equipo involucrado en la incidencia (RF-058); uno de los dos identificadores viene lleno.
     * El nombre de una persona es {@code null} si RLS no la muestra a la sesión (RNF-012).
     */
    public record InvolucradoDto(UUID personaId, UUID equipoId, String nombre) {
    }

    /** Artículo del reglamento citado en la resolución (RF-060). */
    public record ArticuloCitadoDto(UUID id, String numero, String descripcion) {
    }

    /** Folio del expediente al que pertenece una sanción. */
    public record FolioDto(UUID id, String folio) {
    }

    /** Resolución inmutable con sus sanciones (RF-062, RF-065). */
    public record ResolucionDto(UUID id, String instancia, ArticuloCitadoDto articulo, String fundamentos,
                                boolean sinSancion, OffsetDateTime resueltaEn, List<SancionDto> sanciones) {
    }
}

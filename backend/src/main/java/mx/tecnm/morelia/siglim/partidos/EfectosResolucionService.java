package mx.tecnm.morelia.siglim.partidos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.EfectosResolucionRepository.MarcadorPorDefault;
import mx.tecnm.morelia.siglim.partidos.EfectosResolucionRepository.PartidoAfectado;
import mx.tecnm.morelia.siglim.partidos.eventos.PartidoFinalizadoPorResolucion;
import mx.tecnm.morelia.siglim.partidos.eventos.ResultadoCorregido;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Efectos automáticos de una resolución disciplinaria sobre los partidos (B-22.1, RF-131, RF-132, DEC-32,
 * DEC-302). Lo llama la resolución del expediente (M-09) dentro de su transacción: si un efecto falla, la
 * resolución completa se revierte (RNF-004). El permiso ({@code disciplina.expediente:RESOLVER}) ya lo exigió
 * quien llama.
 *
 * <ul>
 *   <li><b>Partidos restantes (RF-132).</b> Los partidos {@code PROGRAMADO}, {@code REPROGRAMADO} o
 *       {@code SUSPENDIDO} de la temporada del equipo dado de baja se otorgan por default al rival: resultado
 *       con origen {@code RESOLUCION}, {@code por_default} y el marcador por default de los parámetros vigentes
 *       (DEC-24), y el partido pasa a {@code FINALIZADO} (trigger de la migración
 *       {@code 20261203150000}). Audita {@code OTORGAR_DEFAULT_RESTANTE} por partido y publica
 *       {@link PartidoFinalizadoPorResolucion} (foto de la tabla y avance de la liguilla).</li>
 *   <li><b>Sanción retroactiva (RF-131).</b> En los partidos {@code FINALIZADO} de la temporada en que la
 *       persona estuvo en la alineación, su equipo pierde por default: versión nueva del resultado, como una
 *       corrección (RF-052, RN-024). Si ese equipo ya había perdido el partido, el resultado se conserva y no se
 *       crea versión [PROPUESTA] DEC-302. Audita {@code APLICAR_SANCION_RETROACTIVA} por partido y publica
 *       {@link ResultadoCorregido}. La tabla vigente lo refleja al calcularse (RN-022); las fotos por jornada
 *       no cambian (DEC-274).</li>
 *   <li><b>Sin parámetros vigentes</b> no hay marcador por default: {@code 409 RF-100}, como en la cédula, y nada se guarda.</li>
 *   <li><b>Auditoría (RF-093).</b> M-08, con identificadores, folio y marcadores; sin nombres de personas.</li>
 * </ul>
 *
 * <p>Refs: B-22.1, RF-131, RF-132, RF-052, RF-093, RN-022, RN-024, RNF-004, DEC-24, DEC-32, DEC-274, DEC-302,
 * ADR-0006
 */
@Service
public class EfectosResolucionService {

    static final String OTORGAR = "OTORGAR_DEFAULT_RESTANTE";
    static final String RETROACTIVA = "APLICAR_SANCION_RETROACTIVA";
    private static final String MODULO = "M-08";

    private final EfectosResolucionRepository efectos;
    private final ResultadosRepository resultados;
    private final PartidosRepository partidos;
    private final AuditoriaService auditoria;
    private final MotivoOperacion motivoOperacion;
    private final ApplicationEventPublisher eventos;
    private final UUID ligaId;

    EfectosResolucionService(EfectosResolucionRepository efectos, ResultadosRepository resultados,
            PartidosRepository partidos, AuditoriaService auditoria, MotivoOperacion motivoOperacion,
            ApplicationEventPublisher eventos, SiglimPropiedades propiedades) {
        this.efectos = efectos;
        this.resultados = resultados;
        this.partidos = partidos;
        this.auditoria = auditoria;
        this.motivoOperacion = motivoOperacion;
        this.eventos = eventos;
        this.ligaId = propiedades.ligaId();
    }

    /**
     * Otorga por default al rival los partidos pendientes del equipo dado de baja (RF-132).
     *
     * @return los partidos finalizados, en orden de fecha
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UUID> otorgarRestantes(ResolucionAplicada resolucion, UUID equipoId) {
        List<PartidoAfectado> pendientes = efectos.pendientes(ligaId, resolucion.temporadaId(), equipoId);
        if (pendientes.isEmpty()) {
            return List.of();
        }
        MarcadorPorDefault marcador = marcadorDefault(resolucion.temporadaId());
        UUID perfil = UsuarioActual.idRequerido();
        List<UUID> otorgados = new ArrayList<>();
        for (PartidoAfectado partido : pendientes) {
            UUID ganador = partido.rival(equipoId);
            String motivo = "Otorgado por default a " + partido.nombre(ganador) + " por la baja de "
                    + partido.nombre(equipoId) + " (expediente " + resolucion.folio() + ")";
            motivoOperacion.fijar(motivo);
            boolean pierdeLocal = partido.esLocal(equipoId);
            int golesLocal = pierdeLocal ? marcador.perdedor() : marcador.ganador();
            int golesVisitante = pierdeLocal ? marcador.ganador() : marcador.perdedor();
            UUID resultado = resultados.insertarDeResolucion(partido.id(), resolucion.resolucionId(), golesLocal,
                    golesVisitante, null, null, true, motivo, perfil);
            partidos.cambiarEstado(partido.id(), EstadoPartido.FINALIZADO);

            Map<String, Object> detalle = detalle(partido.id(), resolucion);
            detalle.put("equipoDadoDeBajaId", equipoId.toString());
            detalle.put("ganadorId", ganador.toString());
            detalle.put("estadoAnterior", partido.estado().name());
            detalle.put("marcador", golesLocal + "-" + golesVisitante);
            auditoria.registrar(new EventoAuditoria(ligaId, MODULO, OTORGAR, "partidos", partido.id().toString(),
                    motivo, detalle));
            eventos.publishEvent(new PartidoFinalizadoPorResolucion(ligaId, partido.id(), resultado));
            otorgados.add(partido.id());
        }
        return otorgados;
    }

    /**
     * Declara perdidos por su equipo los partidos finalizados en que se alineó la persona sancionada con efecto
     * retroactivo (RF-131).
     *
     * @return partidos cambiados y partidos que se conservaron porque el equipo ya los había perdido
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public EfectoRetroactivo aplicarRetroactiva(ResolucionAplicada resolucion, UUID personaId) {
        List<PartidoAfectado> jugados = efectos.alineadaEn(ligaId, resolucion.temporadaId(), personaId);
        List<UUID> perdidos = new ArrayList<>();
        List<UUID> conservados = new ArrayList<>();
        MarcadorPorDefault marcador = null;
        for (PartidoAfectado partido : jugados) {
            UUID equipo = partido.alineadoPor();
            boolean esLocal = partido.esLocal(equipo);
            int propios = esLocal ? partido.golesLocal() : partido.golesVisitante();
            int ajenos = esLocal ? partido.golesVisitante() : partido.golesLocal();
            if (propios < ajenos) {
                conservados.add(partido.id());
                continue;
            }
            if (marcador == null) {
                marcador = marcadorDefault(resolucion.temporadaId());
            }
            efectos.bloquear(partido.id());
            String motivo = "Perdido por default por " + partido.nombre(equipo) + ": alineó a una persona "
                    + "sancionada con efecto retroactivo (expediente " + resolucion.folio() + ")";
            motivoOperacion.fijar(motivo);
            int golesLocal = esLocal ? marcador.perdedor() : marcador.ganador();
            int golesVisitante = esLocal ? marcador.ganador() : marcador.perdedor();
            UUID resultado = resultados.insertarDeResolucion(partido.id(), resolucion.resolucionId(), golesLocal,
                    golesVisitante, null, null, true, motivo, UsuarioActual.idRequerido());

            Map<String, Object> detalle = detalle(partido.id(), resolucion);
            detalle.put("equipoSancionadoId", equipo.toString());
            detalle.put("marcadorAnterior", partido.golesLocal() + "-" + partido.golesVisitante());
            detalle.put("marcadorNuevo", golesLocal + "-" + golesVisitante);
            auditoria.registrar(new EventoAuditoria(ligaId, MODULO, RETROACTIVA, "resultados", resultado.toString(),
                    motivo, detalle));
            eventos.publishEvent(new ResultadoCorregido(ligaId, partido.id(), resultado));
            perdidos.add(partido.id());
        }
        return new EfectoRetroactivo(perdidos, conservados);
    }

    private MarcadorPorDefault marcadorDefault(UUID temporadaId) {
        return efectos.marcadorDefault(temporadaId).orElseThrow(() -> ReglaNegocioException.conflicto("RF-100",
                "La temporada no tiene parámetros vigentes: sin el marcador por default no se pueden aplicar los "
                        + "efectos de la resolución. Configura los parámetros de la temporada."));
    }

    private static Map<String, Object> detalle(UUID partidoId, ResolucionAplicada resolucion) {
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("partidoId", partidoId.toString());
        detalle.put("resolucionId", resolucion.resolucionId().toString());
        detalle.put("folio", resolucion.folio());
        return detalle;
    }

    /** Resolución que ordena los efectos: su id, el folio del expediente y la temporada. */
    public record ResolucionAplicada(UUID resolucionId, String folio, UUID temporadaId) {
    }

    /** Resultado de la sanción retroactiva: partidos declarados perdidos y partidos que ya estaban perdidos. */
    public record EfectoRetroactivo(List<UUID> perdidos, List<UUID> conservados) {
    }
}

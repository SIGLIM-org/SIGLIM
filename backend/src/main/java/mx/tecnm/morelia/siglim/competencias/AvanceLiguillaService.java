package mx.tecnm.morelia.siglim.competencias;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.competencias.AvanceLiguillaRepository.FaseBloqueada;
import mx.tecnm.morelia.siglim.competencias.AvanceLiguillaRepository.LlaveBloqueada;
import mx.tecnm.morelia.siglim.competencias.AvanceLiguillaRepository.PartidoDeLlave;
import mx.tecnm.morelia.siglim.competencias.AvanceLlave.Equipos;
import mx.tecnm.morelia.siglim.competencias.AvanceLlave.Marcador;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaAprobada;
import mx.tecnm.morelia.siglim.partidos.eventos.PartidoFinalizadoPorResolucion;
import mx.tecnm.morelia.siglim.partidos.eventos.ResultadoCorregido;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Avance de la liguilla con el resultado oficial (M-10, B-25.2).
 *
 * <ul>
 *   <li><b>Cuándo (DEC-297, ADR-0006).</b> Oyentes síncronos de {@link CedulaAprobada} y de
 *       {@link ResultadoCorregido}, en la misma transacción que la aprobación o la corrección
 *       ({@code MANDATORY}): si el avance falla, nada se guarda (RNF-004). Un partido sin llave (fase
 *       regular) se ignora. Este módulo (nivel 9) escucha a {@code partidos} (nivel 7) sin que
 *       {@code partidos} lo conozca.</li>
 *   <li><b>Ganador (RF-079).</b> Más goles del resultado vigente; con empate, más penales
 *       ({@link AvanceLlave#ganador}). La cédula y la corrección rechazan antes un empate sin ganador en
 *       penales ({@code 422 RF-047}).</li>
 *   <li><b>Avance (RF-080, DEC-293).</b> Llena {@code llaves.ganador_id} y coloca al ganador en la llave
 *       siguiente: provisionalmente en A si está vacía; con el segundo ganador, A es el de siembra menor
 *       ({@code clasificados_fase}) y juega de local. Audita {@code AVANZAR_LLAVE}.</li>
 *   <li><b>Final (RF-081).</b> Registra campeón (el ganador) y subcampeón (el otro) y deja la fase
 *       {@code CONCLUIDA}; audita además {@code CONCLUIR_FASE}.</li>
 *   <li><b>Corrección por resolución (DEC-298).</b> Si el ganador recalculado con la versión vigente es el
 *       mismo, nada cambia. Si cambió: en la final se intercambian campeón y subcampeón; si la llave
 *       siguiente ya tiene un partido no cancelado o ganador, {@code 409 RF-080} y la corrección se revierte;
 *       si no, se cambia el ganador y se reemplaza al equipo en la llave siguiente, que se vuelve a ordenar
 *       por siembra. Audita {@code CORREGIR_AVANCE}.</li>
 *   <li><b>Candados.</b> Fase y después llaves con {@code FOR UPDATE} (ver {@link AvanceLiguillaRepository}).</li>
 *   <li><b>Auditoría (RF-093).</b> En M-10, sin motivo propio (el de la aprobación o la corrección ya quedó
 *       en su auditoría) y solo con identificadores.</li>
 * </ul>
 *
 * <p>Refs: B-25.2, B-22.1, RF-079, RF-080, RF-081, RF-093, RNF-004, DEC-28, DEC-293, DEC-297, DEC-298, ADR-0006
 */
@Service
public class AvanceLiguillaService {

    static final String AVANZAR = "AVANZAR_LLAVE";
    static final String CONCLUIR = "CONCLUIR_FASE";
    static final String CORREGIR = "CORREGIR_AVANCE";
    private static final String MODULO = "M-10";

    private final AvanceLiguillaRepository avances;
    private final AuditoriaService auditoria;

    AvanceLiguillaService(AvanceLiguillaRepository avances, AuditoriaService auditoria) {
        this.avances = avances;
        this.auditoria = auditoria;
    }

    /** Decide la llave del partido y avanza al ganador, o cierra la liguilla si era la final (DEC-297). */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void alAprobarCedula(CedulaAprobada evento) {
        decidir(evento.ligaId(), evento.partidoId());
    }

    /**
     * Igual que {@link #alAprobarCedula}: un partido de llave pendiente que una resolución otorgó por default al
     * rival (B-22.1, RF-132) también decide la llave.
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void alFinalizarPorResolucion(PartidoFinalizadoPorResolucion evento) {
        decidir(evento.ligaId(), evento.partidoId());
    }

    private void decidir(UUID ligaId, UUID partidoId) {
        PartidoDeLlave partido = avances.partidoDeLlave(ligaId, partidoId).orElse(null);
        if (partido == null) {
            return;
        }
        FaseBloqueada fase = avances.bloquearFase(partido.faseId());
        LlaveBloqueada llave = avances.bloquearLlave(partido.llaveId());
        if (llave.ganadorId() != null) {
            throw new IllegalStateException("La llave " + llave.id() + " ya tiene ganador");
        }
        Marcador marcador = marcadorVigente(partido);
        UUID ganador = AvanceLlave.ganador(marcador, partido.equipoLocalId(), partido.equipoVisitanteId());
        avances.fijarGanador(llave.id(), ganador);

        if (llave.siguienteLlaveId() != null) {
            LlaveBloqueada siguiente = avances.bloquearLlave(llave.siguienteLlaveId());
            Equipos equipos = AvanceLlave.colocar(new Equipos(siguiente.equipoAId(), siguiente.equipoBId()), ganador,
                    avances.siembras(fase.id()));
            avances.fijarEquipos(siguiente.id(), equipos.equipoAId(), equipos.equipoBId());
        }

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("faseId", fase.id().toString());
        detalle.put("ronda", llave.ronda());
        detalle.put("orden", llave.orden());
        detalle.put("partidoId", partido.id().toString());
        detalle.put("ganadorId", ganador.toString());
        detalle.put("porPenales", AvanceLlave.porPenales(marcador));
        detalle.put("siguienteLlaveId", llave.siguienteLlaveId() == null ? null : llave.siguienteLlaveId().toString());
        auditar(ligaId, AVANZAR, "llaves", llave.id(), detalle);

        if (llave.siguienteLlaveId() == null) {
            concluir(ligaId, fase, ganador, otro(partido, ganador));
        }
    }

    /**
     * Recalcula el ganador de la llave con la versión vigente después de una corrección por resolución
     * (DEC-298).
     *
     * @throws ReglaNegocioException 409 {@code RF-080} si el ganador cambia y la llave siguiente ya tiene
     *                               partido o ganador; la corrección se revierte
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void alCorregirResultado(ResultadoCorregido evento) {
        PartidoDeLlave partido = avances.partidoDeLlave(evento.ligaId(), evento.partidoId()).orElse(null);
        if (partido == null) {
            return;
        }
        FaseBloqueada fase = avances.bloquearFase(partido.faseId());
        LlaveBloqueada llave = avances.bloquearLlave(partido.llaveId());
        if (llave.ganadorId() == null) {
            return;
        }
        UUID anterior = llave.ganadorId();
        UUID nuevo = AvanceLlave.ganador(marcadorVigente(partido), partido.equipoLocalId(),
                partido.equipoVisitanteId());
        if (nuevo.equals(anterior)) {
            return;
        }

        if (llave.siguienteLlaveId() == null) {
            avances.fijarGanador(llave.id(), nuevo);
            avances.concluir(fase.id(), nuevo, anterior);
        } else {
            LlaveBloqueada siguiente = avances.bloquearLlave(llave.siguienteLlaveId());
            if (siguiente.ganadorId() != null || avances.tienePartidoActivo(siguiente.id())) {
                throw ReglaNegocioException.conflicto("RF-080",
                        "La siguiente ronda ya tiene partido: cancélalo antes de corregir este resultado.");
            }
            avances.fijarGanador(llave.id(), nuevo);
            Equipos equipos = AvanceLlave.reemplazar(new Equipos(siguiente.equipoAId(), siguiente.equipoBId()),
                    anterior, nuevo, avances.siembras(fase.id()));
            avances.fijarEquipos(siguiente.id(), equipos.equipoAId(), equipos.equipoBId());
        }

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("faseId", fase.id().toString());
        detalle.put("partidoId", partido.id().toString());
        detalle.put("ganadorAnteriorId", anterior.toString());
        detalle.put("ganadorNuevoId", nuevo.toString());
        detalle.put("siguienteLlaveId", llave.siguienteLlaveId() == null ? null : llave.siguienteLlaveId().toString());
        auditar(evento.ligaId(), CORREGIR, "llaves", llave.id(), detalle);
    }

    private void concluir(UUID ligaId, FaseBloqueada fase, UUID campeon, UUID subcampeon) {
        avances.concluir(fase.id(), campeon, subcampeon);
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("grupoId", fase.grupoId().toString());
        detalle.put("campeonId", campeon.toString());
        detalle.put("subcampeonId", subcampeon.toString());
        auditar(ligaId, CONCLUIR, "fases", fase.id(), detalle);
    }

    private Marcador marcadorVigente(PartidoDeLlave partido) {
        return avances.resultadoVigente(partido.id())
                .orElseThrow(() -> new IllegalStateException("El partido " + partido.id() + " no tiene resultado vigente"));
    }

    private static UUID otro(PartidoDeLlave partido, UUID ganador) {
        return ganador.equals(partido.equipoLocalId()) ? partido.equipoVisitanteId() : partido.equipoLocalId();
    }

    private void auditar(UUID ligaId, String accion, String entidad, UUID entidadId, Map<String, Object> detalle) {
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, accion, entidad, entidadId.toString(), null, detalle));
    }
}

package mx.tecnm.morelia.siglim.disciplina;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.disciplina.AperturaExpedientesRepository.IncidenciaQueAbre;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaAprobada;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Abre automáticamente un expediente {@code ABIERTO} por cada incidencia de la cédula aprobada cuyo tipo lo
 * pide (H-27.1, RF-057, RN-046, criterio 1 de H-27).
 *
 * <ul>
 *   <li><b>Misma transacción (ADR-0006).</b> Oyente síncrono de {@link CedulaAprobada} que exige la
 *       transacción de la aprobación ({@link Propagation#MANDATORY}): la cédula, el resultado oficial y los
 *       expedientes se confirman juntos, y un error aquí revierte la aprobación (RNF-004, arquitectura §5.1).
 *       {@code partidos} no depende de este paquete.</li>
 *   <li><b>Sin {@code Autorizacion.exigir}.</b> Es un efecto del sistema (el actor de RF-057 es Sistema)
 *       sobre una aprobación ya autorizada, como los avisos y los cobros automáticos; RLS sigue aplicando
 *       ({@code expedientes_crear}).</li>
 *   <li><b>Involucrados (RF-058).</b> No se copian: el expediente apunta a la incidencia, y sus personas y
 *       equipos son los de {@code incidencia_involucrados} (así los usa {@code expediente_visible}).</li>
 *   <li><b>Una sola vez.</b> Una cédula {@code APROBADA} no vuelve a aprobarse (ERS §4.3.2), así que cada
 *       incidencia abre su expediente una vez; {@code UNIQUE (incidencia_id)} es la última garantía.</li>
 *   <li><b>Folio [PROPUESTA].</b> {@code EXP-<año de inicio de la temporada>-<consecutivo de 4 dígitos>},
 *       único por liga, como el ejemplo de convenciones de API §6.4 ({@code EXP-2026-0007}); ningún
 *       documento fija su formato. El consecutivo lo da {@code siguiente_consecutivo_expediente}, que
 *       serializa dos aprobaciones simultáneas.</li>
 *   <li><b>Quién abre.</b> {@code abierto_por} es el perfil de la sesión que aprobó la cédula (árbitro
 *       central o Comisión de Arbitraje), el mismo que el trigger guarda en el historial.</li>
 *   <li><b>Auditoría (RF-093).</b> {@code ABRIR_EXPEDIENTE} por expediente con folio, origen, incidencia,
 *       cédula, partido, tipo y número de involucrados; sin la descripción ni datos personales.</li>
 * </ul>
 *
 * <p>Refs: H-27.1, RF-057, RF-058, RF-093, RF-125, RN-046, DEC-22, ADR-0006
 */
@Component
class AperturaExpedientes {

    /** [PROPUESTA] Prefijo del folio del expediente, del ejemplo de convenciones de API §6.4. */
    static final String PREFIJO_FOLIO = "EXP-";
    static final String MOTIVO = "Expediente abierto por una incidencia de la cédula aprobada";

    private static final String MODULO = "M-09";
    private static final String ENTIDAD = "expedientes";

    private final AperturaExpedientesRepository expedientes;
    private final AuditoriaService auditoria;
    private final MotivoOperacion motivoOperacion;
    private final Supplier<UUID> identificadores;

    @Autowired
    AperturaExpedientes(AperturaExpedientesRepository expedientes, AuditoriaService auditoria,
            MotivoOperacion motivoOperacion) {
        this(expedientes, auditoria, motivoOperacion, UUID::randomUUID);
    }

    AperturaExpedientes(AperturaExpedientesRepository expedientes, AuditoriaService auditoria,
            MotivoOperacion motivoOperacion, Supplier<UUID> identificadores) {
        this.expedientes = expedientes;
        this.auditoria = auditoria;
        this.motivoOperacion = motivoOperacion;
        this.identificadores = identificadores;
    }

    /**
     * Abre los expedientes de las incidencias de la cédula aprobada que lo requieren (RF-057, RN-046).
     *
     * @return los expedientes abiertos, en el orden de sus incidencias; vacío si ninguna lo pide
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ExpedienteAbierto> alAprobarCedula(CedulaAprobada evento) {
        List<IncidenciaQueAbre> incidencias = expedientes.incidenciasQueAbren(evento.ligaId(), evento.cedulaId());
        if (incidencias.isEmpty()) {
            return List.of();
        }
        UUID perfil = UsuarioActual.idRequerido();
        // El motivo lo guarda el trigger en el historial del expediente (RN-021); la aprobación ya se escribió.
        motivoOperacion.fijar(MOTIVO);
        List<ExpedienteAbierto> abiertos = new ArrayList<>();
        for (IncidenciaQueAbre incidencia : incidencias) {
            String prefijo = PREFIJO_FOLIO + incidencia.anio() + "-";
            String folio = prefijo + String.format("%04d", expedientes.siguienteConsecutivo(evento.ligaId(), prefijo));
            UUID id = identificadores.get();
            expedientes.insertar(id, evento.ligaId(), incidencia.temporadaId(), folio, incidencia.incidenciaId(),
                    incidencia.descripcion(), perfil);
            auditar(evento, id, folio, incidencia);
            abiertos.add(new ExpedienteAbierto(id, folio, incidencia.incidenciaId()));
        }
        return List.copyOf(abiertos);
    }

    private void auditar(CedulaAprobada evento, UUID expedienteId, String folio, IncidenciaQueAbre incidencia) {
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("folio", folio);
        detalle.put("origen", "INCIDENCIA");
        detalle.put("incidenciaId", incidencia.incidenciaId().toString());
        detalle.put("cedulaId", evento.cedulaId().toString());
        detalle.put("partidoId", evento.partidoId().toString());
        detalle.put("tipoIncidencia", incidencia.tipoCodigo());
        detalle.put("involucrados", incidencia.involucrados());
        auditoria.registrar(new EventoAuditoria(evento.ligaId(), MODULO, "ABRIR_EXPEDIENTE", ENTIDAD,
                expedienteId.toString(), MOTIVO, detalle));
    }

    /** Expediente abierto por una incidencia: identificador, folio e incidencia de origen. */
    public record ExpedienteAbierto(UUID id, String folio, UUID incidenciaId) {
    }
}

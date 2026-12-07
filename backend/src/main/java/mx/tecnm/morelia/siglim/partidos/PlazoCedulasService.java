package mx.tecnm.morelia.siglim.partidos;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.EjecutorSistema;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.partidos.CedulaRepository.CedulaPlazoVencidoFila;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaPlazoVencido;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Tarea programada que marca el plazo de validación vencido de las cédulas (RF-124, ADR-0009, H-17.2).
 *
 * <ul>
 *   <li><b>Regla (DEC-227).</b> Marca {@code plazo_vencido = true} en las cédulas de la liga
 *       {@code PENDIENTE_VALIDACION}, sin marca y con {@code plazo_vence_en <= ahora} según el
 *       {@link Clock} inyectado. No cambia quién puede aprobar: el plazo efectivo de DEC-224 ya habilita a
 *       la Comisión aunque la tarea no haya corrido ({@link CedulaRepository#PLAZO_VENCIDO}); la marca solo
 *       adelanta lo que ese cálculo ya decide y dispara el aviso.</li>
 *   <li><b>Idempotencia (ADR-0009 §2).</b> Un solo {@code UPDATE} condicional con {@code RETURNING}; solo
 *       las filas devueltas se auditan y publican evento. Repetir la tarea no cambia nada ni avisa dos
 *       veces, y como la condición es «ya llegó», una ejecución tardía se pone al corriente (§3). La marca
 *       es de la ronda de validación: la devolución y el reenvío la limpian, y la ronda nueva puede
 *       volver a vencer (DEC-228).</li>
 *   <li><b>Usuario Sistema (ADR-0009 §4).</b> Corre con {@link EjecutorSistema}: la auditoría
 *       {@code MARCAR_PLAZO_VENCIDO} (M-08) queda a nombre del perfil Sistema con el motivo fijo
 *       {@value #MOTIVO} (RN-021, DEC-229). No pasa por {@code Autorizacion.exigir}: no es la acción de una
 *       persona. No hay fila en {@code cedula_estado_historial} porque el estado no cambia.</li>
 *   <li><b>Atomicidad (RNF-015).</b> Marca, auditoría, eventos y avisos van en una transacción: si algo
 *       falla, se revierte completa y la siguiente ejecución lo vuelve a intentar.</li>
 *   <li><b>Cuándo corre.</b> Con el cron {@code siglim.tareas.plazo-cedulas.cron} (cada 5 minutos por
 *       defecto <b>[PROPUESTA]</b>, ADR-0009 §5) y una vez al arrancar, por si el backend estuvo apagado.
 *       Ambas se apagan con {@code siglim.tareas.plazo-cedulas.habilitada=false}, como en las pruebas, que
 *       llaman a {@link #marcarVencidas()} directamente.</li>
 *   <li><b>Bitácora (ADR-0009 §6).</b> Un {@code INFO} por ejecución que marcó alguna cédula, con la
 *       cantidad y la duración y sin datos personales; un error se registra como {@code ERROR} sin
 *       detener el planificador.</li>
 *   <li><b>Avisos (DEC-230).</b> Cada cédula marcada publica {@link CedulaPlazoVencido}; notificaciones
 *       avisa a la Comisión de Arbitraje y al árbitro central en la misma transacción (ADR-0010).</li>
 * </ul>
 *
 * <p>Refs: H-17.2, RF-124, RF-142, RN-021, RNF-015, DEC-224, DEC-227, DEC-228, DEC-229, DEC-230, ADR-0006,
 * ADR-0009, ADR-0010
 */
@Service
public class PlazoCedulasService {

    static final String MOTIVO = "vencimiento automático del plazo de validación";
    private static final Logger log = LoggerFactory.getLogger(PlazoCedulasService.class);
    private static final String MODULO = "M-08";
    private static final String ACCION = "MARCAR_PLAZO_VENCIDO";
    private static final String ENTIDAD = "cedulas";

    private final CedulaRepository cedulas;
    private final AuditoriaService auditoria;
    private final MotivoOperacion motivoOperacion;
    private final ApplicationEventPublisher eventos;
    private final EjecutorSistema ejecutorSistema;
    private final TransactionTemplate transaccion;
    private final Clock reloj;
    private final UUID ligaId;
    private final boolean habilitada;

    PlazoCedulasService(CedulaRepository cedulas, AuditoriaService auditoria, MotivoOperacion motivoOperacion,
            ApplicationEventPublisher eventos, EjecutorSistema ejecutorSistema, PlatformTransactionManager transacciones,
            Clock reloj, SiglimPropiedades propiedades,
            @Value("${siglim.tareas.plazo-cedulas.habilitada:true}") boolean habilitada) {
        this.cedulas = cedulas;
        this.auditoria = auditoria;
        this.motivoOperacion = motivoOperacion;
        this.eventos = eventos;
        this.ejecutorSistema = ejecutorSistema;
        this.transaccion = new TransactionTemplate(transacciones);
        this.reloj = reloj;
        this.ligaId = propiedades.ligaId();
        this.habilitada = habilitada;
    }

    /** Ejecución periódica (ADR-0009 §5); el cron se configura en {@code application.yml}. */
    @Scheduled(cron = "${siglim.tareas.plazo-cedulas.cron:0 */5 * * * *}", zone = "America/Mexico_City")
    void ejecutarProgramada() {
        ejecutarSiEstaHabilitada("programada");
    }

    /** Ponerse al corriente al arrancar, por si el backend estuvo apagado cuando vencieron plazos. */
    @EventListener(ApplicationReadyEvent.class)
    void ejecutarAlArrancar() {
        ejecutarSiEstaHabilitada("al arrancar");
    }

    /**
     * Marca, como el perfil Sistema, las cédulas pendientes de validación cuyo plazo ya llegó.
     *
     * @return cuántas cédulas se marcaron en esta ejecución
     * @throws RuntimeException si algo falla; la transacción ya se revirtió completa
     */
    public int marcarVencidas() {
        long inicio = System.nanoTime();
        OffsetDateTime ahora = OffsetDateTime.now(reloj);
        List<CedulaPlazoVencidoFila> marcadas = ejecutorSistema.ejecutar(() ->
                transaccion.execute(estado -> marcarEnTransaccion(ahora)));
        int cantidad = marcadas == null ? 0 : marcadas.size();
        if (cantidad > 0) {
            log.info("Plazo de cédulas: {} cédula(s) con el plazo de validación vencido en {} ms", cantidad,
                    Duration.ofNanos(System.nanoTime() - inicio).toMillis());
        }
        return cantidad;
    }

    private List<CedulaPlazoVencidoFila> marcarEnTransaccion(OffsetDateTime ahora) {
        motivoOperacion.fijar(MOTIVO);
        List<CedulaPlazoVencidoFila> marcadas = cedulas.marcarVencidas(ligaId, ahora);
        for (CedulaPlazoVencidoFila cedula : marcadas) {
            auditoria.registrar(new EventoAuditoria(ligaId, MODULO, ACCION, ENTIDAD, cedula.id().toString(), MOTIVO,
                    detalle(cedula)));
            eventos.publishEvent(new CedulaPlazoVencido(ligaId, cedula.id(), cedula.partidoId(),
                    cedula.plazoVenceEn()));
        }
        return marcadas;
    }

    /** Sin datos personales: solo el partido y el plazo (RNF-012, DEC-229). */
    private static Map<String, Object> detalle(CedulaPlazoVencidoFila cedula) {
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("partidoId", cedula.partidoId().toString());
        detalle.put("plazoVenceEn", cedula.plazoVenceEn() == null ? null : cedula.plazoVenceEn().toString());
        detalle.put("plazoVencido", true);
        return detalle;
    }

    /** Un error no debe detener el hilo del planificador: se registra y la siguiente ejecución reintenta. */
    private void ejecutarSiEstaHabilitada(String origen) {
        if (!habilitada) {
            return;
        }
        try {
            marcarVencidas();
        } catch (RuntimeException error) {
            log.error("Plazo de cédulas ({}) falló; no se marcó ninguna cédula y se reintentará en la siguiente "
                    + "ejecución.", origen, error);
        }
    }
}

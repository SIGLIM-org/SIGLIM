package mx.tecnm.morelia.siglim.tesoreria;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.tesoreria.CobroMultaRepository.CobroDeMulta;
import mx.tecnm.morelia.siglim.tesoreria.CobroMultaRepository.Destino;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cobro de una multa al resolver un expediente (M-09.4 → M-13, B-23.1, RF-133, DEC-30).
 *
 * <ul>
 *   <li><b>Disparo (ADR-0006).</b> Lo llama {@code disciplina.ExpedientesService} dentro de la transacción de
 *       la resolución ({@link Propagation#MANDATORY}): si el cobro falla, la resolución completa se revierte
 *       (RNF-004). No pasa por {@code Autorizacion.exigir}: es un efecto del sistema sobre una resolución ya
 *       autorizada con {@code disciplina.expediente:RESOLVER}; RLS sigue aplicando ({@code cobros_crear}).</li>
 *   <li><b>Qué se crea (H-29).</b> Un cobro {@code MULTA} en {@code PENDIENTE} con el monto de la sanción y
 *       {@code sancion_id}, en la misma tabla y con los mismos estados que los cobros de H-29: aparece en
 *       {@code GET /cobros} y en los adeudos, y lo vence la tarea de RF-141.</li>
 *   <li><b>A quién se carga (RF-133) [PROPUESTA].</b> Sanción a un club: al club. A un equipo: a su club y
 *       al equipo. A un jugador: al club y al equipo de su registro en la temporada del expediente (el
 *       {@code ACTIVO} o {@code SUSPENDIDO} o, si ya no hay, el más reciente no rechazado). Sin registro no
 *       hay a quién cargarlo: {@code 422 RF-133} y la resolución no se guarda.</li>
 *   <li><b>Periodo de pago [PROPUESTA].</b> Empieza el día de la resolución y termina
 *       {@code siglim.tesoreria.multas.dias-para-pagar} días después (15 por defecto), en
 *       {@code America/Mexico_City}. El ERS no fija el plazo.</li>
 *   <li><b>Concepto.</b> «Multa · Expediente EXP-… · Art. …», sin nombres ni datos personales (RNF-012).</li>
 *   <li><b>Auditoría (RF-093).</b> {@code GENERAR_COBRO} en {@code M-13} (entidad {@code cobros}) con sanción,
 *       club, equipo, tipo, monto, fechas y estado, en la misma transacción.</li>
 * </ul>
 *
 * <p>Refs: B-23.1, RF-133, RF-093, RF-137, RF-140, RF-141, RNF-004, RNF-012, DEC-30, ADR-0006
 */
@Service
public class CobroMultaService {

    static final String MOTIVO = "cobro de la multa dictada en una resolución disciplinaria";
    private static final String MODULO = "M-13";
    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");
    private static final int LONGITUD_CONCEPTO = 200;

    private final CobroMultaRepository repositorio;
    private final AuditoriaService auditoria;
    private final Clock reloj;
    private final int diasParaPagar;

    CobroMultaService(CobroMultaRepository repositorio, AuditoriaService auditoria, Clock reloj,
            @Value("${siglim.tesoreria.multas.dias-para-pagar:15}") int diasParaPagar) {
        if (diasParaPagar < 0) {
            throw new IllegalArgumentException(
                    "siglim.tesoreria.multas.dias-para-pagar no puede ser negativo: " + diasParaPagar);
        }
        this.repositorio = repositorio;
        this.auditoria = auditoria;
        this.reloj = reloj;
        this.diasParaPagar = diasParaPagar;
    }

    /**
     * Crea el cobro {@code PENDIENTE} de la multa en la transacción de la resolución y lo audita.
     *
     * @return el identificador del cobro
     * @throws ReglaNegocioException {@code 422 RF-133} si no hay club al que cargar la multa
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID generar(MultaSancionada multa) {
        if (multa.monto().signum() <= 0) {
            throw new IllegalArgumentException("El monto de la multa debe ser mayor que cero.");
        }
        Destino destino = destino(multa).orElseThrow(() -> ReglaNegocioException.noProcesable("RF-133",
                multa.personaId() != null
                        ? "El jugador sancionado no tiene registro en la temporada: no hay club al que cargar la multa."
                        : "A quien se sanciona no existe en la liga: no hay club al que cargar la multa."));
        LocalDate hoy = LocalDate.now(reloj.withZone(ZONA_DE_NEGOCIO));
        CobroDeMulta cobro = new CobroDeMulta(multa.sancionId(), destino, concepto(multa), multa.monto(), hoy,
                hoy.plusDays(diasParaPagar));
        UUID id = repositorio.insertar(multa.ligaId(), cobro, UsuarioActual.idRequerido());

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("sancionId", multa.sancionId().toString());
        detalle.put("folio", multa.folio());
        detalle.put("clubId", destino.clubId().toString());
        detalle.put("equipoId", destino.equipoId() == null ? null : destino.equipoId().toString());
        detalle.put("tipo", TipoCobro.MULTA.name());
        detalle.put("monto", cobro.monto());
        detalle.put("periodoInicio", cobro.periodoInicio().toString());
        detalle.put("fechaLimite", cobro.fechaLimite().toString());
        detalle.put("estado", EstadoCobro.PENDIENTE.name());
        auditoria.registrar(new EventoAuditoria(multa.ligaId(), MODULO, "GENERAR_COBRO", "cobros", id.toString(),
                MOTIVO, detalle));
        return id;
    }

    private Optional<Destino> destino(MultaSancionada multa) {
        if (multa.personaId() != null) {
            return repositorio.destinoDeJugador(multa.ligaId(), multa.temporadaId(), multa.personaId());
        }
        if (multa.equipoId() != null) {
            return repositorio.destinoDeEquipo(multa.ligaId(), multa.equipoId());
        }
        return repositorio.destinoDeClub(multa.ligaId(), multa.clubId());
    }

    /** «Multa · Expediente EXP-2035-0001 · Art. 12», recortado a 200 caracteres. */
    static String concepto(MultaSancionada multa) {
        StringBuilder texto = new StringBuilder("Multa");
        if (multa.folio() != null && !multa.folio().isBlank()) {
            texto.append(" · Expediente ").append(multa.folio().strip());
        }
        if (multa.articuloNumero() != null && !multa.articuloNumero().isBlank()) {
            texto.append(" · Art. ").append(multa.articuloNumero().strip());
        }
        return texto.length() <= LONGITUD_CONCEPTO ? texto.toString()
                : texto.substring(0, LONGITUD_CONCEPTO - 1) + "…";
    }
}

package mx.tecnm.morelia.siglim.notificaciones;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.config.PropiedadesInvitacion;
import mx.tecnm.morelia.siglim.notificaciones.NotificacionRepository.DatosJornada;
import mx.tecnm.morelia.siglim.notificaciones.NotificacionRepository.DatosPartido;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaDevuelta;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaEnviada;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaPlazoVencido;
import mx.tecnm.morelia.siglim.programacion.eventos.JornadaPublicada;
import mx.tecnm.morelia.siglim.tesoreria.TipoCobro;
import mx.tecnm.morelia.siglim.tesoreria.eventos.CobroVencido;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Escribe los avisos de RF-142 al escuchar los eventos de dominio de los demás módulos (M-14.1).
 *
 * <ul>
 *   <li><b>Misma transacción (ADR-0010 §1).</b> Cada oyente es síncrono y exige la transacción de
 *       quien publica el evento ({@link Propagation#MANDATORY}): el aviso existe si y solo si la
 *       operación se confirma, y un error aquí la revierte (RNF-004). Ningún otro módulo depende de
 *       este paquete (ADR-0006).</li>
 *   <li><b>Sin {@code Autorizacion.exigir}.</b> Es un efecto del sistema sobre una operación ya
 *       autorizada, como los cobros automáticos; RLS sigue aplicando ({@code notificaciones_crear}).</li>
 *   <li><b>Destinatarios por permiso (ADR-0007).</b> Nunca por nombre de rol; ver
 *       {@link NotificacionRepository}. Sin destinatarios no se escribe nada y la operación sigue.</li>
 *   <li><b>Contenido (RNF-012).</b> Qué pasó y un enlace a la pantalla del trámite; sin CURP, nombres
 *       de personas, documentos ni datos de menores. Los textos son plantillas de este módulo
 *       (ADR-0010 §6).</li>
 *   <li><b>Enlaces (DEC-232) [PROPUESTA].</b> Rutas definitivas de la interfaz: la validación del árbitro
 *       ({@code /app/partidos/{id}/validacion}, F-27), la bandeja filtrada de la Comisión
 *       ({@code /app/cedulas?plazoVencido=true}, F-28) y la captura ({@code /app/partidos/{id}/cedula},
 *       F-26). Los avisos ya guardados conservan el suyo.</li>
 *   <li><b>Correo (B-32.1, RF-143, DEC-267).</b> Con {@code siglim.correo.habilitado}, cada aviso encola su
 *       correo en {@code correos_salientes} en la misma transacción, para los perfiles activos con correo;
 *       {@link EnvioCorreosService} lo envía después. Asunto «SIGLIM · título», el texto del aviso y el
 *       enlace absoluto al trámite <b>[PROPUESTA]</b>, hasta las plantillas de B-32.2.</li>
 * </ul>
 *
 * <p>Refs: H-25.1, H-17.2, B-32.1, RF-121, RF-122, RF-123, RF-124, RF-141, RF-142, RF-143, RNF-004, RNF-012, DEC-230,
 * DEC-231, DEC-232, DEC-267, ADR-0006, ADR-0007, ADR-0010
 */
@Component
class OyenteAvisos {

    static final String PERMISO_COBROS = "tesoreria.cobro:CONSULTAR";
    static final String PERMISO_JORNADAS = "programacion.jornada:CONSULTAR";
    static final String PERMISO_APROBAR_VENCIDA = "partidos.cedula:APROBAR_VENCIDA";
    static final String PERMISO_CAPTURAR = "partidos.cedula:CAPTURAR";

    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FECHA_Y_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Locale MEXICO = Locale.forLanguageTag("es-MX");

    static final int LARGO_ASUNTO = 200;

    private final NotificacionRepository notificaciones;
    private final CorreoSalienteRepository correos;
    private final boolean conCorreo;
    private final String origenFrontend;

    OyenteAvisos(NotificacionRepository notificaciones, CorreoSalienteRepository correos,
            PropiedadesCorreo propiedadesCorreo, PropiedadesInvitacion propiedadesInvitacion) {
        this.notificaciones = notificaciones;
        this.correos = correos;
        this.conCorreo = propiedadesCorreo.habilitado();
        this.origenFrontend = propiedadesInvitacion.origenFrontend();
    }

    /**
     * Cédula enviada a validación → aviso al árbitro central designado (RF-122, criterio 1 de H-25).
     *
     * @return cuántos avisos se escribieron
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public int alEnviarCedula(CedulaEnviada evento) {
        List<UUID> arbitros = notificaciones.arbitrosCentrales(evento.ligaId(), evento.partidoId());
        if (arbitros.isEmpty()) {
            return 0;
        }
        String partido = partido(evento.ligaId(), evento.partidoId());
        String cuerpo = "La cédula de " + partido + " espera tu validación";
        if (evento.plazoVenceEn() != null) {
            cuerpo += " antes del " + fechaYHora(evento.plazoVenceEn());
        }
        avisar(arbitros, EventoAviso.CEDULA_PENDIENTE, "Cédula pendiente de validación",
                cuerpo + ".", enlaceValidacion(evento.partidoId()));
        return arbitros.size();
    }

    /**
     * Plazo del árbitro vencido → aviso a la Comisión de Arbitraje ({@code partidos.cedula:APROBAR_VENCIDA}
     * en ámbito {@code LIGA}) y al árbitro central vigente (RF-124, DEC-230). Quien está en los dos grupos
     * recibe solo el de la Comisión.
     *
     * @return cuántos avisos se escribieron
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public int alVencerPlazoCedula(CedulaPlazoVencido evento) {
        List<UUID> comision = notificaciones.usuariosDeLiga(evento.ligaId(), PERMISO_APROBAR_VENCIDA);
        List<UUID> arbitros = new ArrayList<>(notificaciones.arbitrosCentrales(evento.ligaId(), evento.partidoId()));
        arbitros.removeAll(comision);
        if (comision.isEmpty() && arbitros.isEmpty()) {
            return 0;
        }
        String partido = partido(evento.ligaId(), evento.partidoId());
        String titulo = "Cédula con plazo vencido";
        avisar(comision, EventoAviso.CEDULA_VENCIDA, titulo,
                "Venció el plazo del árbitro para validar la cédula de " + partido
                        + ". La Comisión de Arbitraje ya puede aprobarla.",
                "/app/cedulas?plazoVencido=true");
        avisar(arbitros, EventoAviso.CEDULA_VENCIDA, titulo,
                "Venció tu plazo para validar la cédula de " + partido
                        + ". Aún puedes validarla; la Comisión de Arbitraje ya puede aprobarla.",
                enlaceValidacion(evento.partidoId()));
        return comision.size() + arbitros.size();
    }

    /**
     * Cédula devuelta → aviso al capturista original si sigue activo y puede reabrirla; si no, a los perfiles
     * con {@code partidos.cedula:CAPTURAR} en ámbito {@code LIGA} <b>[PROPUESTA]</b> (RF-123, DEC-231). Nunca
     * copia las observaciones (RNF-012): se leen en la cédula.
     *
     * @return cuántos avisos se escribieron
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public int alDevolverCedula(CedulaDevuelta evento) {
        List<UUID> destinatarios = evento.capturistaId() == null ? List.of()
                : notificaciones.conPermiso(evento.ligaId(), List.of(evento.capturistaId()), PERMISO_CAPTURAR);
        if (destinatarios.isEmpty()) {
            // [PROPUESTA] DEC-231: el capturista ya no está activo o perdió el permiso; avisa a quien puede reabrirla.
            destinatarios = notificaciones.usuariosDeLiga(evento.ligaId(), PERMISO_CAPTURAR);
        }
        String cuerpo = "El árbitro devolvió la cédula de " + partido(evento.ligaId(), evento.partidoId())
                + " con observaciones. Revísalas, reábrela y vuelve a enviarla.";
        avisar(destinatarios, EventoAviso.CEDULA_DEVUELTA, "Cédula devuelta", cuerpo,
                "/app/partidos/" + evento.partidoId() + "/cedula");
        return destinatarios.size();
    }

    /**
     * Cobro vencido → aviso a la directiva del club deudor (RF-141).
     *
     * @return cuántos avisos se escribieron
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public int alVencerCobro(CobroVencido evento) {
        List<UUID> directivas = notificaciones.directivasDeClubes(evento.ligaId(), Set.of(evento.clubId()),
                PERMISO_COBROS);
        String cuerpo = "Venció un cobro de " + tipo(evento.tipo()) + " por " + monto(evento.monto())
                + " MXN con fecha límite del " + evento.fechaLimite().format(FECHA) + ".";
        avisar(directivas, EventoAviso.COBRO_VENCIDO, "Cobro vencido", cuerpo, "/app/tesoreria");
        return directivas.size();
    }

    /**
     * Jornada publicada → aviso a la directiva de cada club que juega en ella (RF-121, RF-142).
     *
     * @return cuántos avisos se escribieron
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public int alPublicarJornada(JornadaPublicada evento) {
        DatosJornada jornada = notificaciones.datosJornada(evento.ligaId(), evento.jornadaId()).orElse(null);
        if (jornada == null) {
            return 0;
        }
        List<UUID> directivas = notificaciones.directivasDeClubes(evento.ligaId(), jornada.clubes(),
                PERMISO_JORNADAS);
        String cuerpo = "Se publicó la jornada " + jornada.numero() + " de " + jornada.categoria() + " – "
                + jornada.grupo() + ". Consulta tus partidos.";
        avisar(directivas, EventoAviso.PROGRAMACION_PUBLICADA, "Programación publicada", cuerpo,
                "/app/programacion/jornadas");
        return directivas.size();
    }

    /** Escribe el aviso y, con el correo habilitado, encola su correo en la misma transacción (B-32.1). */
    private void avisar(List<UUID> destinatarios, EventoAviso evento, String titulo, String cuerpo, String enlace) {
        List<UUID> avisos = notificaciones.insertar(destinatarios, evento, titulo, cuerpo, enlace);
        if (conCorreo) {
            correos.encolar(avisos, asunto(titulo), cuerpoCorreo(cuerpo, enlace));
        }
    }

    /** «SIGLIM · título», dentro del largo de {@code correos_salientes.asunto}. */
    static String asunto(String titulo) {
        String asunto = "SIGLIM · " + titulo;
        return asunto.length() <= LARGO_ASUNTO ? asunto : asunto.substring(0, LARGO_ASUNTO);
    }

    /** El texto del aviso y el enlace absoluto al trámite [PROPUESTA]; las plantillas son de B-32.2. */
    String cuerpoCorreo(String cuerpo, String enlace) {
        return cuerpo + "\n\nConsulta el trámite en SIGLIM: " + origenFrontend + enlace
                + "\n\nEste aviso lo envía SIGLIM, Liga Municipal de Futbol Amateur Morelia. No respondas a este correo.";
    }

    /** «Local vs Visitante (jornada N)», o «tu partido» si no se encuentra. */
    private String partido(UUID ligaId, UUID partidoId) {
        return notificaciones.datosPartido(ligaId, partidoId).map(OyenteAvisos::partido).orElse("tu partido");
    }

    /** Pantalla de validación del árbitro (F-27, DEC-232). */
    private static String enlaceValidacion(UUID partidoId) {
        return "/app/partidos/" + partidoId + "/validacion";
    }

    private static String partido(DatosPartido datos) {
        return datos.local() + " vs " + datos.visitante() + " (jornada " + datos.jornada() + ")";
    }

    private static String fechaYHora(OffsetDateTime momento) {
        return momento.atZoneSameInstant(ZONA_DE_NEGOCIO).format(FECHA_Y_HORA);
    }

    private static String monto(BigDecimal monto) {
        NumberFormat formato = NumberFormat.getCurrencyInstance(MEXICO);
        return formato.format(monto);
    }

    private static String tipo(TipoCobro tipo) {
        return switch (tipo) {
            case ARBITRAJE -> "arbitraje";
            case CANCHA -> "cancha";
            case MULTA -> "multa";
            case MANUAL -> "cuota";
        };
    }
}

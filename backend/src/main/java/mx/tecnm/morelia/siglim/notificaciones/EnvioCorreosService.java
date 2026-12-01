package mx.tecnm.morelia.siglim.notificaciones;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.regex.Pattern;
import mx.tecnm.morelia.siglim.compartido.contexto.EjecutorSistema;
import mx.tecnm.morelia.siglim.notificaciones.CorreoSalienteRepository.CorreoPendiente;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Tarea programada que despacha la bandeja de salida de correos (RF-143, ADR-0010 punto 2, B-32.1).
 *
 * <ul>
 *   <li><b>Sin bloquear la operación de negocio.</b> Los correos se encolan en la transacción del evento
 *       ({@link OyenteAvisos}) y esta tarea los envía después; si el proveedor falla, la cédula, el cobro o
 *       la jornada ya quedaron confirmados (RNF-004).</li>
 *   <li><b>Un correo por transacción (DEC-264).</b> Toma uno con {@code FOR UPDATE SKIP LOCKED}, lo envía y
 *       lo marca en la misma transacción; hasta {@code siglim.correo.lote} por ejecución <b>[PROPUESTA]</b>.
 *       Si la base falla al marcarlo, el correo vuelve a {@code PENDIENTE} y puede repetirse una vez: se
 *       prefiere un duplicado a perder un aviso.</li>
 *   <li><b>Reintentos (ADR-0010 punto 2, DEC-264).</b> Ante un error del proveedor espera 1, 2, 4 y 8
 *       minutos <b>[PROPUESTA]</b>; el quinto fallo lo deja {@code FALLIDO} para revisión.</li>
 *   <li><b>Sin datos personales (RNF-012).</b> Ni la bitácora ni {@code ultimo_error} llevan el
 *       destinatario: los correos del mensaje de error se reemplazan por {@value #CORREO_OCULTO}.</li>
 *   <li><b>Usuario Sistema (ADR-0009 §4).</b> Corre con {@link EjecutorSistema}. No se audita: enviar un aviso
 *       no es una operación crítica y el estado queda en la propia bandeja.</li>
 *   <li><b>Cuándo corre.</b> Con el cron {@code siglim.tareas.envio-correos.cron} (cada minuto
 *       <b>[PROPUESTA]</b>), solo si {@code siglim.correo.habilitado} y
 *       {@code siglim.tareas.envio-correos.habilitada} son verdaderos; las pruebas llaman a
 *       {@link #enviarPendientes()} directamente.</li>
 * </ul>
 *
 * <p>Refs: B-32.1, RF-143, RNF-004, RNF-012, DEC-263, DEC-264, ADR-0009, ADR-0010
 */
@Service
class EnvioCorreosService {

    static final int MAXIMO_INTENTOS = 5;
    static final String CORREO_OCULTO = "<correo>";
    private static final int LARGO_ERROR = 500;
    private static final Pattern CORREO = Pattern.compile("[\\w.%+-]+@[\\w.-]+");
    private static final Logger log = LoggerFactory.getLogger(EnvioCorreosService.class);

    /** Resultado de una ejecución: enviados, reintentos programados y correos que quedaron fallidos. */
    record Resultado(int enviados, int reintentos, int fallidos) {
    }

    private enum Desenlace { ENVIADO, REINTENTO, FALLIDO }

    private final CorreoSalienteRepository correos;
    private final EnvioCorreo envio;
    private final EjecutorSistema ejecutorSistema;
    private final TransactionTemplate transaccion;
    private final Clock reloj;
    private final PropiedadesCorreo propiedades;
    private final boolean habilitada;

    EnvioCorreosService(CorreoSalienteRepository correos, EnvioCorreo envio, EjecutorSistema ejecutorSistema,
            PlatformTransactionManager transacciones, Clock reloj, PropiedadesCorreo propiedades,
            @Value("${siglim.tareas.envio-correos.habilitada:true}") boolean habilitada) {
        propiedades.exigirCompleta();
        this.correos = correos;
        this.envio = envio;
        this.ejecutorSistema = ejecutorSistema;
        this.transaccion = new TransactionTemplate(transacciones);
        this.reloj = reloj;
        this.propiedades = propiedades;
        this.habilitada = habilitada;
    }

    /** Ejecución periódica; el cron se configura en {@code application.yml}. */
    @Scheduled(cron = "${siglim.tareas.envio-correos.cron:30 * * * * *}", zone = "America/Mexico_City")
    void ejecutarProgramada() {
        if (!habilitada || !propiedades.habilitado()) {
            return;
        }
        try {
            enviarPendientes();
        } catch (RuntimeException error) {
            log.error("Envío de correos: la ejecución falló ({}); se reintentará en la siguiente.",
                    error.getClass().getSimpleName());
        }
    }

    /**
     * Envía, como el perfil Sistema, hasta un lote de correos pendientes cuyo intento ya toca.
     *
     * @return cuántos se enviaron, cuántos se reprogramaron y cuántos quedaron fallidos
     */
    Resultado enviarPendientes() {
        long inicio = System.nanoTime();
        int enviados = 0;
        int reintentos = 0;
        int fallidos = 0;
        for (int i = 0; i < Math.max(propiedades.lote(), 1); i++) {
            Optional<Desenlace> desenlace = ejecutorSistema.ejecutar(() ->
                    Optional.ofNullable(transaccion.execute(estado -> despacharUno())));
            if (desenlace.isEmpty()) {
                break;
            }
            switch (desenlace.get()) {
                case ENVIADO -> enviados++;
                case REINTENTO -> reintentos++;
                case FALLIDO -> fallidos++;
            }
        }
        if (enviados + reintentos + fallidos > 0) {
            log.info("Envío de correos: {} enviado(s), {} por reintentar y {} fallido(s) en {} ms", enviados,
                    reintentos, fallidos, Duration.ofNanos(System.nanoTime() - inicio).toMillis());
        }
        return new Resultado(enviados, reintentos, fallidos);
    }

    /** @return el desenlace del correo tomado, o {@code null} si no queda ninguno por enviar */
    private Desenlace despacharUno() {
        OffsetDateTime ahora = OffsetDateTime.now(reloj);
        CorreoPendiente correo = correos.tomarSiguiente(ahora).orElse(null);
        if (correo == null) {
            return null;
        }
        try {
            envio.enviar(correo.destinatario(), correo.asunto(), correo.cuerpo());
        } catch (RuntimeException error) {
            int intentos = correo.intentos() + 1;
            boolean fallido = intentos >= MAXIMO_INTENTOS;
            OffsetDateTime proximo = fallido ? null : ahora.plus(espera(intentos));
            correos.registrarFallo(correo.id(), intentos, proximo, fallido, describir(error));
            log.warn("Envío de correos: el correo {} falló en el intento {} ({}){}", correo.id(), intentos,
                    error.getClass().getSimpleName(), fallido ? " y quedó FALLIDO" : "");
            return fallido ? Desenlace.FALLIDO : Desenlace.REINTENTO;
        }
        correos.marcarEnviado(correo.id(), OffsetDateTime.now(reloj));
        return Desenlace.ENVIADO;
    }

    /** Espera antes del siguiente intento: 1, 2, 4 y 8 minutos después del 1.º al 4.º fallo [PROPUESTA]. */
    static Duration espera(int intentosHechos) {
        return Duration.ofMinutes(1L << (intentosHechos - 1));
    }

    /** Tipo y mensaje del error, sin correos (RNF-012) y recortado al largo de la bitácora. */
    static String describir(RuntimeException error) {
        String mensaje = error.getMessage() == null ? "" : ": " + CORREO.matcher(error.getMessage())
                .replaceAll(CORREO_OCULTO);
        String texto = error.getClass().getSimpleName() + mensaje;
        return texto.length() <= LARGO_ERROR ? texto : texto.substring(0, LARGO_ERROR);
    }
}

package mx.tecnm.morelia.siglim.notificaciones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.contexto.EjecutorSistema;
import mx.tecnm.morelia.siglim.notificaciones.CorreoSalienteRepository.CorreoPendiente;
import mx.tecnm.morelia.siglim.notificaciones.EnvioCorreosService.Resultado;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** Reglas de {@link EnvioCorreosService} (B-32.1) con un doble del proveedor. Sin Spring ni base de datos. */
class EnvioCorreosServiceTest {

    private static final OffsetDateTime AHORA = OffsetDateTime.parse("2031-03-12T10:30:00Z");
    private static final PropiedadesCorreo.Smtp SMTP = new PropiedadesCorreo.Smtp(
            "email-smtp.us-east-2.amazonaws.com", 587, "usuario", "secreto", Duration.ofSeconds(10));

    private final CorreoSalienteRepository correos = mock(CorreoSalienteRepository.class);
    private final EnvioCorreo envio = mock(EnvioCorreo.class);
    private final PlatformTransactionManager transacciones = mock(PlatformTransactionManager.class);

    @BeforeEach
    void preparar() {
        given(transacciones.getTransaction(any())).willReturn(new SimpleTransactionStatus());
    }

    @AfterEach
    void cerrar() {
        SecurityContextHolder.clearContext();
    }

    private EnvioCorreosService servicio(int lote, boolean habilitado, boolean tareaHabilitada) {
        return new EnvioCorreosService(correos, envio, new EjecutorSistema(), transacciones,
                Clock.fixed(AHORA.toInstant(), ZoneOffset.UTC),
                new PropiedadesCorreo(habilitado, "avisos@siglim.test", lote, SMTP), tareaHabilitada);
    }

    private static CorreoPendiente pendiente(int intentos) {
        return new CorreoPendiente(UUID.randomUUID(), "capturista@siglim.test", "SIGLIM · Cédula devuelta",
                "Texto del aviso", intentos);
    }

    @Test
    @DisplayName("RF-143: envía el correo y lo marca ENVIADO en la misma transacción")
    void enviaYMarca() {
        CorreoPendiente correo = pendiente(0);
        given(correos.tomarSiguiente(AHORA)).willReturn(Optional.of(correo), Optional.empty());

        Resultado resultado = servicio(20, true, true).enviarPendientes();

        assertThat(resultado).isEqualTo(new Resultado(1, 0, 0));
        verify(envio).enviar("capturista@siglim.test", "SIGLIM · Cédula devuelta", "Texto del aviso");
        verify(correos).marcarEnviado(correo.id(), AHORA);
        verify(correos, never()).registrarFallo(any(), anyInt(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("DEC-268 [PROPUESTA]: un fallo del proveedor reprograma el correo para 1 minuto después, sin el destinatario en el error")
    void falloReprograma() {
        CorreoPendiente correo = pendiente(0);
        given(correos.tomarSiguiente(AHORA)).willReturn(Optional.of(correo), Optional.empty());
        org.mockito.BDDMockito.willThrow(new MailSendException("Invalid Addresses: capturista@siglim.test"))
                .given(envio).enviar(anyString(), anyString(), anyString());

        Resultado resultado = servicio(20, true, true).enviarPendientes();

        assertThat(resultado).isEqualTo(new Resultado(0, 1, 0));
        verify(correos).registrarFallo(correo.id(), 1, AHORA.plusMinutes(1), false,
                "MailSendException: Invalid Addresses: <correo>");
        verify(correos, never()).marcarEnviado(any(), any());
    }

    @Test
    @DisplayName("ADR-0010 §2: el quinto fallo deja el correo FALLIDO y sin siguiente intento")
    void quintoFalloEsFallido() {
        CorreoPendiente correo = pendiente(4);
        given(correos.tomarSiguiente(AHORA)).willReturn(Optional.of(correo), Optional.empty());
        org.mockito.BDDMockito.willThrow(new MailSendException("Throttling"))
                .given(envio).enviar(anyString(), anyString(), anyString());

        Resultado resultado = servicio(20, true, true).enviarPendientes();

        assertThat(resultado).isEqualTo(new Resultado(0, 0, 1));
        verify(correos).registrarFallo(eq(correo.id()), eq(5), isNull(), eq(true), eq("MailSendException: Throttling"));
    }

    @Test
    @DisplayName("DEC-268 [PROPUESTA]: espera 1, 2, 4 y 8 minutos entre intentos")
    void esperaCreciente() {
        assertThat(EnvioCorreosService.espera(1)).isEqualTo(Duration.ofMinutes(1));
        assertThat(EnvioCorreosService.espera(2)).isEqualTo(Duration.ofMinutes(2));
        assertThat(EnvioCorreosService.espera(3)).isEqualTo(Duration.ofMinutes(4));
        assertThat(EnvioCorreosService.espera(4)).isEqualTo(Duration.ofMinutes(8));
    }

    @Test
    @DisplayName("RNF-012: el error guardado oculta cualquier correo y se recorta a 500 caracteres")
    void describeSinCorreos() {
        String descripcion = EnvioCorreosService.describir(new IllegalStateException(
                "Rechazado para ana.perez+liga@correo.mx y luis@ejemplo.com " + "x".repeat(600)));

        assertThat(descripcion).startsWith("IllegalStateException: Rechazado para <correo> y <correo> ")
                .doesNotContain("@").hasSize(500);
        assertThat(EnvioCorreosService.describir(new IllegalStateException())).isEqualTo("IllegalStateException");
    }

    @Test
    @DisplayName("DEC-268 [PROPUESTA]: despacha como máximo el lote configurado por ejecución")
    void respetaElLote() {
        given(correos.tomarSiguiente(AHORA)).willReturn(Optional.of(pendiente(0)));

        Resultado resultado = servicio(3, true, true).enviarPendientes();

        assertThat(resultado.enviados()).isEqualTo(3);
        verify(envio, times(3)).enviar(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("DEC-267: con el correo apagado o la tarea apagada, la ejecución programada no toca la bandeja")
    void apagadoNoEnvia() {
        servicio(20, false, true).ejecutarProgramada();
        servicio(20, true, false).ejecutarProgramada();

        verifyNoInteractions(correos, envio);
    }

    @Test
    @DisplayName("DEC-267: habilitar el correo sin remitente o sin SMTP falla al arrancar con la variable que falta")
    void configuracionIncompleta() {
        assertThatThrownBy(() -> new PropiedadesCorreo(true, " ", 20, SMTP).exigirCompleta())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("SIGLIM_CORREO_REMITENTE");
        assertThatThrownBy(() -> new PropiedadesCorreo(true, "avisos@siglim.test", 20,
                new PropiedadesCorreo.Smtp("", 587, "u", "c", null)).exigirCompleta())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("SIGLIM_SMTP_HOST");
        new PropiedadesCorreo(false, null, 20, null).exigirCompleta();
        assertThat(SMTP.toString()).doesNotContain("secreto");
    }

    @Test
    @DisplayName("ADR-0010 §6: asunto «SIGLIM · título» dentro de 200 caracteres")
    void asunto() {
        assertThat(OyenteAvisos.asunto("Cédula devuelta")).isEqualTo("SIGLIM · Cédula devuelta");
        assertThat(OyenteAvisos.asunto("x".repeat(300))).hasSize(OyenteAvisos.LARGO_ASUNTO);
    }
}

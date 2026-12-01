package mx.tecnm.morelia.siglim.notificaciones;

import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

/**
 * Envío por SMTP con {@link JavaMailSenderImpl} hacia Amazon SES en modo sandbox (B-32.1, ADR-0010 punto 3,
 * DEC-263).
 *
 * <p>El cliente se arma aquí con {@code siglim.correo.smtp} y no con la autoconfiguración de
 * {@code spring.mail}: así, con el correo apagado, no existe un {@code JavaMailSender} que el indicador de
 * salud de Actuator intente contactar. La conexión exige STARTTLS (SES no acepta SMTP sin cifrar).
 *
 * <p>Refs: B-32.1, RF-143, DEC-263, ADR-0010
 */
@Component
class EnvioCorreoSmtp implements EnvioCorreo {

    private final JavaMailSenderImpl cliente;
    private final String remitente;

    EnvioCorreoSmtp(PropiedadesCorreo propiedades) {
        this.remitente = propiedades.remitente();
        this.cliente = new JavaMailSenderImpl();
        PropiedadesCorreo.Smtp smtp = propiedades.smtp();
        if (smtp == null) {
            return;
        }
        cliente.setHost(smtp.host());
        cliente.setPort(smtp.puerto());
        cliente.setUsername(smtp.usuario());
        cliente.setPassword(smtp.contrasena());
        cliente.setDefaultEncoding(StandardCharsets.UTF_8.name());
        Properties opciones = cliente.getJavaMailProperties();
        opciones.put("mail.transport.protocol", "smtp");
        opciones.put("mail.smtp.auth", "true");
        opciones.put("mail.smtp.starttls.enable", "true");
        opciones.put("mail.smtp.starttls.required", "true");
        if (smtp.tiempoEspera() != null) {
            String milisegundos = String.valueOf(smtp.tiempoEspera().toMillis());
            opciones.put("mail.smtp.connectiontimeout", milisegundos);
            opciones.put("mail.smtp.timeout", milisegundos);
            opciones.put("mail.smtp.writetimeout", milisegundos);
        }
    }

    @Override
    public void enviar(String destinatario, String asunto, String cuerpo) {
        SimpleMailMessage mensaje = new SimpleMailMessage();
        mensaje.setFrom(remitente);
        mensaje.setTo(destinatario);
        mensaje.setSubject(asunto);
        mensaje.setText(cuerpo);
        cliente.send(mensaje);
    }
}

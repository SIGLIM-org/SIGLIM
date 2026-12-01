package mx.tecnm.morelia.siglim.notificaciones;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración de los avisos por correo (prefijo {@code siglim.correo}, B-32.1, ADR-0010).
 *
 * <p>Los valores vienen de variables de entorno documentadas en {@code backend/.env.example}. La contraseña
 * SMTP es secreta: solo vive en {@code backend/.env} y nunca se registra en la bitácora.
 *
 * @param habilitado si es {@code false} (por defecto) no se encola ni se envía ningún correo (DEC-263)
 * @param remitente  identidad verificada en Amazon SES desde la que se envía
 * @param lote       correos que despacha como máximo cada ejecución de la tarea <b>[PROPUESTA]</b>
 * @param smtp       servidor SMTP del proveedor
 */
@ConfigurationProperties("siglim.correo")
record PropiedadesCorreo(boolean habilitado, String remitente, int lote, Smtp smtp) {

    /**
     * @param host         {@code email-smtp.us-east-2.amazonaws.com} con Amazon SES
     * @param puerto       587 con STARTTLS
     * @param usuario      usuario SMTP de SES (no es la llave de acceso de IAM)
     * @param contrasena   contraseña SMTP de SES
     * @param tiempoEspera límite de conexión, lectura y escritura
     */
    record Smtp(String host, int puerto, String usuario, String contrasena, Duration tiempoEspera) {

        @Override
        public String toString() {
            return "Smtp[host=" + host + ", puerto=" + puerto + "]";
        }
    }

    /**
     * Revisa que la configuración permita enviar.
     *
     * @throws IllegalStateException si el correo está habilitado sin remitente o sin servidor SMTP
     */
    void exigirCompleta() {
        if (!habilitado) {
            return;
        }
        if (vacio(remitente)) {
            throw new IllegalStateException("Define SIGLIM_CORREO_REMITENTE en backend/.env o apaga el correo.");
        }
        if (smtp == null || vacio(smtp.host()) || vacio(smtp.usuario()) || vacio(smtp.contrasena())) {
            throw new IllegalStateException(
                    "Define SIGLIM_SMTP_HOST, SIGLIM_SMTP_USUARIO y SIGLIM_SMTP_CONTRASENA en backend/.env "
                            + "o apaga el correo.");
        }
    }

    private static boolean vacio(String valor) {
        return valor == null || valor.isBlank();
    }
}

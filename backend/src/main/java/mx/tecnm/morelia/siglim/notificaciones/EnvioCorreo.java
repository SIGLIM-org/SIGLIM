package mx.tecnm.morelia.siglim.notificaciones;

/**
 * Puerto de salida hacia el proveedor de correo (B-32.1, ADR-0010 punto 3). La implementación real es
 * {@link EnvioCorreoSmtp}; las pruebas usan un doble para no depender de Amazon SES.
 *
 * <p>Refs: B-32.1, RF-143, ADR-0010
 */
interface EnvioCorreo {

    /**
     * Envía un correo de texto plano.
     *
     * @throws RuntimeException si el proveedor lo rechaza o no responde; la bandeja de salida reintenta
     */
    void enviar(String destinatario, String asunto, String cuerpo);
}

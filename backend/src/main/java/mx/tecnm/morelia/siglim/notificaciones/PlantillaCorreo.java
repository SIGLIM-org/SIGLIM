package mx.tecnm.morelia.siglim.notificaciones;

/**
 * Plantillas en español del correo de cada aviso (B-32.2, RF-143, ADR-0010 punto 6, DEC-269).
 *
 * <p>Todas comparten la misma forma de texto plano: saludo sin nombre, el texto del aviso, la acción que
 * toca y el enlace absoluto al trámite, y un pie que explica por qué llega el correo. No llevan nombres de
 * personas, CURP, observaciones ni datos de menores (RNF-012): el texto del aviso ya los omite y el
 * destinatario se lee en la base, no aquí. Texto plano y no HTML para que se lea igual en cualquier
 * cliente de correo y en el celular.
 *
 * <p>Refs: B-32.2, RF-121, RF-122, RF-123, RF-124, RF-141, RF-143, RNF-012, DEC-269, ADR-0010
 */
enum PlantillaCorreo {

    CEDULA_PENDIENTE(EventoAviso.CEDULA_PENDIENTE, "Valida la cédula en SIGLIM:"),
    CEDULA_VENCIDA(EventoAviso.CEDULA_VENCIDA, "Revisa la cédula en SIGLIM:"),
    CEDULA_DEVUELTA(EventoAviso.CEDULA_DEVUELTA, "Corrige la cédula y vuelve a enviarla en SIGLIM:"),
    COBRO_VENCIDO(EventoAviso.COBRO_VENCIDO, "Consulta tus cobros en SIGLIM:"),
    PROGRAMACION_PUBLICADA(EventoAviso.PROGRAMACION_PUBLICADA, "Consulta la programación en SIGLIM:");

    /** Largo de {@code correos_salientes.asunto}. */
    static final int LARGO_ASUNTO = 200;

    static final String PIE = """
            Recibes este correo porque tienes una cuenta en SIGLIM, el sistema de la Liga Municipal de \
            Futbol Amateur Morelia, y este aviso es de un trámite a tu cargo. También lo encuentras en la \
            campana de avisos de SIGLIM. Este buzón no recibe respuestas.""";

    private final EventoAviso evento;
    private final String accion;

    PlantillaCorreo(EventoAviso evento, String accion) {
        this.evento = evento;
        this.accion = accion;
    }

    static PlantillaCorreo de(EventoAviso evento) {
        for (PlantillaCorreo plantilla : values()) {
            if (plantilla.evento == evento) {
                return plantilla;
            }
        }
        throw new IllegalArgumentException("Sin plantilla de correo para el evento " + evento);
    }

    /** «SIGLIM · título del aviso», dentro del largo de la columna. */
    String asunto(String titulo) {
        String asunto = "SIGLIM · " + titulo;
        return asunto.length() <= LARGO_ASUNTO ? asunto : asunto.substring(0, LARGO_ASUNTO);
    }

    /**
     * @param texto          el texto del aviso, igual al de la campana de la aplicación
     * @param enlaceAbsoluto origen del frontend más la ruta de la pantalla del trámite
     */
    String cuerpo(String texto, String enlaceAbsoluto) {
        return "Hola:\n\n" + texto + "\n\n" + accion + "\n" + enlaceAbsoluto + "\n\n--\n" + PIE + "\n";
    }
}

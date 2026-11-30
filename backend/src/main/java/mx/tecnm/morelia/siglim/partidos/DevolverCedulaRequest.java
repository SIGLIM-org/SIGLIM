package mx.tecnm.morelia.siglim.partidos;

/**
 * Cuerpo de {@code POST /cedulas/{id}/devolucion} (RF-123, DEC-225).
 *
 * @param observaciones lo que el Capturista debe corregir: de 10 a 1000 caracteres tras recortar
 *                      espacios; quedan en el historial de la cédula
 */
public record DevolverCedulaRequest(String observaciones) {
}

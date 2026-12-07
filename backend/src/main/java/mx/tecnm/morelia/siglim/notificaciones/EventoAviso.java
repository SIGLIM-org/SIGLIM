package mx.tecnm.morelia.siglim.notificaciones;

/**
 * Eventos del flujo que generan un aviso dentro de la aplicación (RF-142). Su nombre es el valor de
 * {@code notificaciones.evento}, que la interfaz usa para el icono y el filtro de F-09.
 *
 * <p>Solo están los eventos que ya publica algún módulo. Los demás de RF-142 (expediente abierto,
 * trámite por aprobar y cobro generado) se agregan aquí cuando su módulo publique el evento de dominio
 * (ADR-0006).
 *
 * <p>Refs: H-25.1, H-17.2, RF-123, RF-124, RF-142, DEC-230, DEC-231, ADR-0010
 */
public enum EventoAviso {

    /** Cédula enviada a validación: aviso al árbitro central designado (RF-122). */
    CEDULA_PENDIENTE,

    /** Plazo del árbitro vencido: aviso a la Comisión de Arbitraje y al árbitro central (RF-124). */
    CEDULA_VENCIDA,

    /** Cédula devuelta con observaciones: aviso al capturista (RF-123). */
    CEDULA_DEVUELTA,

    /** Cobro que pasó a {@code VENCIDO}: aviso a la directiva del club deudor (RF-141). */
    COBRO_VENCIDO,

    /** Jornada aprobada y publicada: aviso a la directiva de los clubes que juegan en ella (RF-121). */
    PROGRAMACION_PUBLICADA
}

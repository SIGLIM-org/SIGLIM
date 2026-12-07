package mx.tecnm.morelia.siglim.arbitraje;

import java.time.OffsetDateTime;

/**
 * Filtros del historial de designaciones ({@code GET /api/v1/arbitros/{id}/designaciones} y
 * {@code GET /api/v1/partidos/{id}/designaciones}, DEC-262): {@code vigente} opcional, rango opcional
 * sobre el inicio del partido ({@code desde} incluido, {@code hasta} excluido; solo por árbitro) y
 * paginación (convenciones de API §4). Valida igual que {@link FiltroMisDesignaciones}.
 *
 * <p>Refs: B-10.1, RF-024, DEC-261, DEC-262
 *
 * @param vigente {@code true} solo las vigentes, {@code false} solo las retiradas o sustituidas,
 *                {@code null} todas
 * @param desde   inicio del partido desde (incluido) o {@code null}
 * @param hasta   inicio del partido hasta (excluido) o {@code null}
 * @param pagina  página, desde 0
 * @param tamano  elementos por página, de 1 a 100
 */
public record FiltroHistorialDesignaciones(Boolean vigente, OffsetDateTime desde, OffsetDateTime hasta,
                                           int pagina, int tamano) {

    /** {@code 400 VALIDACION} si la página, el tamaño o el rango no son válidos (mismo texto que «Mis designaciones»). */
    void validar() {
        new FiltroMisDesignaciones(desde, hasta, pagina, tamano).validar();
    }

    /** El mismo historial sin filtros de contenido: sirve para saber si se ve alguna designación (DEC-261). */
    FiltroHistorialDesignaciones sinFiltros() {
        return new FiltroHistorialDesignaciones(null, null, null, 0, 1);
    }
}

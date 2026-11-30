package mx.tecnm.morelia.siglim.portal;

import java.util.UUID;

/**
 * Referencia anidada del portal (convenciones de API §9.1): identificador y nombre de una categoría,
 * un grupo, un equipo o una temporada, para que la interfaz no haga una petición por fila.
 *
 * <p>Refs: H-19.1, RF-089
 */
public record ReferenciaPublicaDto(UUID id, String nombre) {
}

package mx.tecnm.morelia.siglim.disciplina;

import java.util.UUID;

/**
 * Filtros de {@code GET /api/v1/sanciones}: solo vigentes (o solo no vigentes), sujeto y temporada, todos
 * opcionales, con paginación (convenciones de API §4 y §6.9).
 *
 * <p>Refs: H-27.2, RF-063, RF-064
 */
public record FiltroSanciones(Boolean vigente, SujetoSancion sujeto, UUID temporadaId, int pagina, int tamano) {

    /** {@code 400 VALIDACION} si la página o el tamaño no son válidos. */
    void validar() {
        FiltroExpedientes.validarPagina(pagina, tamano);
    }
}

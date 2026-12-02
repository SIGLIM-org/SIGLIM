package mx.tecnm.morelia.siglim.disciplina;

import java.util.UUID;

/**
 * Filtros de {@code GET /api/v1/sanciones}: solo vigentes (o solo no vigentes), sujeto, temporada,
 * publicadas (o no publicadas), categoría y club, todos opcionales, con paginación (convenciones de API §4
 * y §6.9). La categoría y el club se comparan con el {@link SancionDto.ContextoDto contexto} de la sanción.
 *
 * <p>Refs: H-27.2, B-20.1, RF-063, RF-064, RF-066, RF-068
 *
 * @param publicada   {@code true}: con {@code publicadaEn}; {@code false}: sin ella; {@code null}: todas
 * @param categoriaId categoría del catálogo del contexto
 * @param clubId      club del contexto
 */
public record FiltroSanciones(Boolean vigente, SujetoSancion sujeto, UUID temporadaId, Boolean publicada,
                              UUID categoriaId, UUID clubId, int pagina, int tamano) {

    /** Filtro sin los criterios de B-20.1 (publicada, categoría y club). */
    public FiltroSanciones(Boolean vigente, SujetoSancion sujeto, UUID temporadaId, int pagina, int tamano) {
        this(vigente, sujeto, temporadaId, null, null, null, pagina, tamano);
    }

    /** {@code 400 VALIDACION} si la página o el tamaño no son válidos. */
    void validar() {
        FiltroExpedientes.validarPagina(pagina, tamano);
    }
}

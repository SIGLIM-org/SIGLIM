package mx.tecnm.morelia.siglim.disciplina;

import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;

/**
 * Filtros de {@code GET /api/v1/expedientes}: estado y temporada, los dos opcionales, con paginación
 * (convenciones de API §4 y §6.9).
 *
 * <p>Refs: H-27.2, RF-057, RF-058
 */
public record FiltroExpedientes(EstadoExpediente estado, UUID temporadaId, int pagina, int tamano) {

    static final int TAMANO_MAXIMO = 100;

    /** {@code 400 VALIDACION} si la página o el tamaño no son válidos. */
    void validar() {
        validarPagina(pagina, tamano);
    }

    static void validarPagina(int pagina, int tamano) {
        if (pagina < 0 || tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION,
                    "La página empieza en 0 y el tamaño va de 1 a " + TAMANO_MAXIMO + ".");
        }
    }
}

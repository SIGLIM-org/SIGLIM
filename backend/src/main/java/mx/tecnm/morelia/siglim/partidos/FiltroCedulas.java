package mx.tecnm.morelia.siglim.partidos;

import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;

/**
 * Filtros de la bandeja de cédulas {@code GET /api/v1/cedulas} (DEC-222): estado y plazo vencido
 * efectivo (DEC-224), los dos opcionales, con paginación (convenciones de API §4).
 *
 * <p>Refs: H-17.1, RF-123, RF-124, DEC-222, DEC-224
 */
public record FiltroCedulas(EstadoCedula estado, Boolean plazoVencido, int pagina, int tamano) {

    static final int TAMANO_MAXIMO = 100;

    /** {@code 400 VALIDACION} si la página o el tamaño no son válidos. */
    void validar() {
        if (pagina < 0 || tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION,
                    "La página empieza en 0 y el tamaño va de 1 a " + TAMANO_MAXIMO + ".");
        }
    }
}

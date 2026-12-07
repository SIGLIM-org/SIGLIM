package mx.tecnm.morelia.siglim.disciplina;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Cuerpo de {@code POST /api/v1/expedientes/{id}/resoluciones} (RF-062, RF-063).
 *
 * <p>Refs: H-27.2, RF-062, RF-063, RF-065, VAL-012, VAL-013
 *
 * @param articuloId  artículo del reglamento; obligatorio salvo {@code sinSancion} (VAL-012)
 * @param fundamentos motivación de la resolución, de 10 a 4000 caracteres
 * @param sinSancion  {@code true} para resolver sin sanción; entonces {@code sanciones} va vacía
 * @param sanciones   al menos una si no es {@code sinSancion}; hasta 20
 */
public record ResolverExpedienteRequest(UUID articuloId, String fundamentos, Boolean sinSancion,
                                        List<SancionRequest> sanciones) {

    /**
     * Sanción que establece la resolución. {@code tipo} y {@code sujeto} son los del artículo: si se envían
     * y no coinciden, la respuesta es {@code 422 VAL-013}. Un solo identificador del sujeto. Los valores
     * ausentes toman los del artículo.
     *
     * @param partidos     partidos de suspensión ({@code SUSPENSION_PARTIDOS})
     * @param puntos       puntos que se pierden ({@code PERDIDA_PUNTOS})
     * @param monto        monto de la multa ({@code MULTA})
     * @param vigenteDesde inicio de la vigencia; por omisión, la fecha de la resolución
     * @param vigenteHasta fin de la vigencia por fechas; no aplica a la suspensión por partidos
     */
    public record SancionRequest(TipoSancion tipo, SujetoSancion sujeto, UUID personaId, UUID equipoId, UUID clubId,
                                 Integer partidos, Integer puntos, BigDecimal monto, LocalDate vigenteDesde,
                                 LocalDate vigenteHasta) {
    }
}

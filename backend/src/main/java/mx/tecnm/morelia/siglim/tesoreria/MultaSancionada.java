package mx.tecnm.morelia.siglim.tesoreria;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Sanción de multa recién dictada que debe convertirse en cobro (RF-133). La envía M-09 Disciplina al
 * resolver un expediente; Tesorería decide a qué club y equipo se carga.
 *
 * <p>Exactamente uno de {@code personaId}, {@code equipoId} o {@code clubId} identifica al sancionado,
 * igual que en la sanción.
 *
 * <p>Refs: B-23.1, RF-133, DEC-30
 *
 * @param ligaId liga del expediente
 * @param temporadaId temporada del expediente: con ella se busca el equipo de un jugador sancionado
 * @param sancionId sanción {@code MULTA} que origina el cobro ({@code cobros.sancion_id})
 * @param folio folio del expediente, para el concepto del cobro
 * @param articuloNumero número del artículo citado, para el concepto del cobro
 * @param personaId jugador sancionado, o {@code null}
 * @param equipoId equipo sancionado, o {@code null}
 * @param clubId club sancionado, o {@code null}
 * @param monto importe de la multa, mayor que cero
 */
public record MultaSancionada(UUID ligaId, UUID temporadaId, UUID sancionId, String folio, String articuloNumero,
                              UUID personaId, UUID equipoId, UUID clubId, BigDecimal monto) {

    public MultaSancionada {
        Objects.requireNonNull(ligaId, "ligaId");
        Objects.requireNonNull(temporadaId, "temporadaId");
        Objects.requireNonNull(sancionId, "sancionId");
        Objects.requireNonNull(monto, "monto");
        long sujetos = Stream.of(personaId, equipoId, clubId).filter(Objects::nonNull).count();
        if (sujetos != 1) {
            throw new IllegalArgumentException("La multa debe tener exactamente un sancionado.");
        }
    }
}

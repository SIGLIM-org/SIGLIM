package mx.tecnm.morelia.siglim.portal;

import java.time.LocalDate;
import java.util.UUID;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import mx.tecnm.morelia.siglim.temporadas.TipoCategoria;

/**
 * Una fila de {@code v_publica_estructura}: un grupo de una temporada publicada, o una categoría sin
 * grupos ({@code grupoId} nulo). El servicio las agrupa en {@link TemporadaPublicaDto}.
 *
 * <p>Refs: H-19.1, RF-089, DEC-247
 */
record FilaEstructura(UUID temporadaId, String temporada, EstadoTemporada temporadaEstado, LocalDate fechaInicio,
                      LocalDate fechaFin, boolean parametrosDemo, UUID categoriaId, String categoria,
                      TipoCategoria categoriaTipo, Integer categoriaOrden, UUID grupoId, String grupo) {
}

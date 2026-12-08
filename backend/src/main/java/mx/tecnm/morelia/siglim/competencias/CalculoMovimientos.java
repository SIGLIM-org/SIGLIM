package mx.tecnm.morelia.siglim.competencias;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.MovimientoDto;

/**
 * Cálculo de los ascensos y descensos de una categoría con su tabla final (RF-070 a RF-073, DEC-29,
 * DEC-312). Clase pura, sin Spring ni base de datos.
 *
 * <ul>
 *   <li><b>Ascensos.</b> Si la categoría tiene superior, se recorre la tabla desde el primer lugar hasta
 *       reunir {@code ascienden} equipos elegibles. Un equipo con alguna restricción de RN-052 queda en la
 *       propuesta como excluido, con sus causas, y su lugar lo toma el siguiente elegible
 *       <b>[PROPUESTA]</b>: «la elegibilidad forma parte del cálculo» (RN-034).</li>
 *   <li><b>Descensos.</b> Si la categoría tiene inferior, bajan los últimos {@code descienden} de la tabla
 *       que no estén ya en los ascensos (solo ocurre con grupos muy chicos). RN-052 solo restringe el
 *       ascenso.</li>
 * </ul>
 *
 * <p>Refs: B-24.1, RF-070, RF-071, RF-073, RN-034, RN-052, DEC-29, DEC-312
 */
final class CalculoMovimientos {

    private CalculoMovimientos() {
    }

    /**
     * Movimientos de la categoría: primero los ascensos (con los excluidos en su lugar) y luego los
     * descensos, cada uno por posición final.
     *
     * @param categoria     la categoría con su superior y su inferior inmediatas (nulas si no hay)
     * @param tabla         la tabla final de su único grupo, en el orden de {@code calcular_tabla()}
     * @param restricciones las restricciones de RN-052 por equipo; un equipo sin entrada no tiene ninguna
     */
    static List<MovimientoDto> calcular(CategoriaMovimiento categoria, List<EquipoEnTabla> tabla,
            Map<UUID, Restricciones> restricciones, int ascienden, int descienden) {
        Objects.requireNonNull(categoria, "categoria");
        List<EquipoEnTabla> ordenada = tabla.stream()
                .sorted(Comparator.comparingInt(EquipoEnTabla::posicion))
                .toList();
        List<MovimientoDto> movimientos = new ArrayList<>();
        Set<UUID> enPropuesta = new HashSet<>();
        if (categoria.superior() != null && ascienden > 0) {
            int elegibles = 0;
            for (EquipoEnTabla equipo : ordenada) {
                if (elegibles == ascienden) {
                    break;
                }
                Restricciones propias = restricciones.getOrDefault(equipo.equipo().id(), Restricciones.NINGUNA);
                String motivo = propias.motivo(categoria.superior().nombre());
                movimientos.add(new MovimientoDto(equipo.equipo(), TipoMovimiento.ASCENSO, categoria.categoria(),
                        categoria.superior(), equipo.posicion(), motivo != null, motivo));
                enPropuesta.add(equipo.equipo().id());
                if (motivo == null) {
                    elegibles++;
                }
            }
        }
        if (categoria.inferior() != null && descienden > 0) {
            List<EquipoEnTabla> candidatos = new ArrayList<>(ordenada.stream()
                    .filter(equipo -> !enPropuesta.contains(equipo.equipo().id()))
                    .toList());
            int desde = Math.max(0, candidatos.size() - descienden);
            for (EquipoEnTabla equipo : candidatos.subList(desde, candidatos.size())) {
                movimientos.add(new MovimientoDto(equipo.equipo(), TipoMovimiento.DESCENSO, categoria.categoria(),
                        categoria.inferior(), equipo.posicion(), false, null));
            }
        }
        return movimientos;
    }

    /** Categoría de la temporada con sus adyacentes en el catálogo (RF-069, DEC-16). */
    record CategoriaMovimiento(ReferenciaDto categoria, ReferenciaDto superior, ReferenciaDto inferior) {
    }

    /** Equipo y su posición en la tabla final del grupo (RF-070). */
    record EquipoEnTabla(ReferenciaDto equipo, int posicion) {
    }

    /**
     * Restricciones de RN-052 de un equipo (RF-071).
     *
     * @param adeudos             cobros {@code PENDIENTE} o {@code VENCIDO} del equipo o del club sin equipo
     * @param baja                equipo dado de baja o con una sanción de baja no revocada en la temporada
     * @param clubConEquipoArriba su club ya tiene un equipo activo en la categoría superior
     */
    record Restricciones(boolean adeudos, boolean baja, boolean clubConEquipoArriba) {

        static final Restricciones NINGUNA = new Restricciones(false, false, false);

        /** Las causas para el detalle, o {@code null} si el equipo es elegible. */
        String motivo(String categoriaSuperior) {
            List<String> causas = new ArrayList<>();
            if (adeudos) {
                causas.add("Tiene adeudos pendientes o vencidos");
            }
            if (baja) {
                causas.add("Tiene sanción de baja");
            }
            if (clubConEquipoArriba) {
                causas.add("Su club ya tiene equipo en " + categoriaSuperior);
            }
            return causas.isEmpty() ? null : String.join("; ", causas);
        }
    }
}

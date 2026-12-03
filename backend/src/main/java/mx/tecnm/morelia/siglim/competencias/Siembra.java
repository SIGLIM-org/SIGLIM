package mx.tecnm.morelia.siglim.competencias;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Llave fija de eliminación directa con el orden clásico de siembra (DEC-292).
 *
 * <p>{@code orden(2) = [1, 2]} y {@code orden(2k)} reemplaza cada siembra {@code s} de {@code orden(k)}
 * por el par {@code s, 2k + 1 − s}. Para 8: {@code 1, 8, 4, 5, 2, 7, 3, 6}, que forma por pares las
 * llaves de la ronda 1 en orden: 1 vs 8, 4 vs 5, 2 vs 7 y 3 vs 6. Así el 1 y el 2 quedan en mitades
 * opuestas y solo pueden encontrarse en la final, y en cada llave la suma de siembras es {@code n + 1}.
 *
 * <p>Con {@code n} clasificados hay {@code log2(n)} rondas; el ganador de la llave {@code (r, o)} avanza a
 * la llave {@code (r + 1, ⌈o / 2⌉)}. Clase pura, sin Spring ni base de datos.
 *
 * <p>Refs: B-25.1, RF-078, DEC-28, DEC-292
 */
final class Siembra {

    /** Clasificados admitidos: los mismos de {@code ck_parametros_liguilla}. */
    static final Set<Integer> CLASIFICADOS_VALIDOS = Set.of(2, 4, 8, 16, 32);

    private Siembra() {
    }

    /**
     * Orden de las siembras en la ronda 1, de arriba abajo de la llave.
     *
     * @param n clasificados: 2, 4, 8, 16 o 32
     * @throws IllegalArgumentException con otro valor
     */
    static List<Integer> ordenSiembra(int n) {
        validar(n);
        List<Integer> orden = List.of(1, 2);
        for (int tamano = 4; tamano <= n; tamano *= 2) {
            List<Integer> siguiente = new ArrayList<>(tamano);
            for (int siembra : orden) {
                siguiente.add(siembra);
                siguiente.add(tamano + 1 - siembra);
            }
            orden = List.copyOf(siguiente);
        }
        return orden;
    }

    /** Llaves de la ronda 1 en orden: cada par con la mejor siembra (equipo A, local) primero. */
    static List<Par> paresRondaUno(int n) {
        List<Integer> orden = ordenSiembra(n);
        List<Par> pares = new ArrayList<>(n / 2);
        for (int i = 0; i < orden.size(); i += 2) {
            int una = orden.get(i);
            int otra = orden.get(i + 1);
            pares.add(new Par(i / 2 + 1, Math.min(una, otra), Math.max(una, otra)));
        }
        return pares;
    }

    /** Número de rondas: {@code log2(n)}. */
    static int rondas(int n) {
        validar(n);
        return Integer.numberOfTrailingZeros(n);
    }

    /** Llaves que tiene la ronda {@code ronda} con {@code n} clasificados. */
    static int llavesEnRonda(int n, int ronda) {
        if (ronda < 1 || ronda > rondas(n)) {
            throw new IllegalArgumentException("Ronda fuera de rango: " + ronda);
        }
        return n >> ronda;
    }

    /** Orden, en la ronda siguiente, de la llave a la que avanza el ganador de la llave {@code orden}. */
    static int ordenSiguiente(int orden) {
        if (orden < 1) {
            throw new IllegalArgumentException("Orden fuera de rango: " + orden);
        }
        return (orden + 1) / 2;
    }

    private static void validar(int n) {
        if (!CLASIFICADOS_VALIDOS.contains(n)) {
            throw new IllegalArgumentException("Clasificados no admitidos: " + n + " (2, 4, 8, 16 o 32)");
        }
    }

    /**
     * Llave de la ronda 1.
     *
     * @param orden    posición de la llave en la ronda (1 = arriba)
     * @param siembraA la mejor siembra: equipo A y local (DEC-292)
     * @param siembraB la otra siembra: equipo B
     */
    record Par(int orden, int siembraA, int siembraB) {
    }
}

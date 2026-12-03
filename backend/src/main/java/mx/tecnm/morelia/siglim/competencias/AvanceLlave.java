package mx.tecnm.morelia.siglim.competencias;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Reglas puras del avance de la liguilla (DEC-297, DEC-298): quién gana un partido de llave y cómo quedan
 * el equipo A y el B de la llave siguiente. Sin Spring ni base de datos.
 *
 * <ul>
 *   <li><b>Ganador.</b> Más goles; con empate, más penales. Un empate sin penales (o con penales
 *       empatados) no tiene ganador: la cédula y la corrección lo rechazan antes con {@code 422 RF-047},
 *       así que aquí es un error de programación ({@link IllegalStateException}).</li>
 *   <li><b>Lugar en la llave siguiente.</b> El primer ganador que llega queda provisionalmente como A;
 *       cuando llega el segundo, A es el de siembra menor (el mejor sembrado, que juega de local, DEC-293)
 *       y B el otro.</li>
 * </ul>
 *
 * <p>Refs: B-25.2, RF-079, RF-080, RF-081, DEC-28, DEC-293, DEC-297, DEC-298
 */
final class AvanceLlave {

    private AvanceLlave() {
    }

    /**
     * Equipo que gana el partido de la llave.
     *
     * @param marcador    resultado oficial vigente
     * @param localId     equipo local del partido
     * @param visitanteId equipo visitante del partido
     * @throws IllegalStateException si el marcador es empate y los penales faltan o también empatan
     */
    static UUID ganador(Marcador marcador, UUID localId, UUID visitanteId) {
        if (marcador.golesLocal() != marcador.golesVisitante()) {
            return marcador.golesLocal() > marcador.golesVisitante() ? localId : visitanteId;
        }
        if (marcador.penalesLocal() == null || marcador.penalesVisitante() == null
                || marcador.penalesLocal().equals(marcador.penalesVisitante())) {
            throw new IllegalStateException("Empate sin ganador por penales en un partido de llave: "
                    + marcador.golesLocal() + "-" + marcador.golesVisitante());
        }
        return marcador.penalesLocal() > marcador.penalesVisitante() ? localId : visitanteId;
    }

    /** {@code true} si el ganador se decidió en penales: el marcador en goles fue empate. */
    static boolean porPenales(Marcador marcador) {
        return marcador.golesLocal() == marcador.golesVisitante();
    }

    /**
     * Coloca al ganador en la llave siguiente: en A si está vacía; si ya tiene un equipo, ordena los dos
     * por siembra.
     *
     * @param siembras siembra de cada clasificado de la fase ({@code clasificados_fase})
     * @throws IllegalStateException si la llave siguiente ya está completa
     */
    static Equipos colocar(Equipos siguiente, UUID ganadorId, Map<UUID, Integer> siembras) {
        if (siguiente.equipoAId() == null && siguiente.equipoBId() == null) {
            return new Equipos(ganadorId, null);
        }
        if (siguiente.equipoAId() != null && siguiente.equipoBId() != null) {
            throw new IllegalStateException("La llave siguiente ya tiene sus dos equipos");
        }
        UUID presente = siguiente.equipoAId() != null ? siguiente.equipoAId() : siguiente.equipoBId();
        return porSiembra(presente, ganadorId, siembras);
    }

    /**
     * Cambia en la llave siguiente al ganador anterior por el nuevo, después de una corrección (DEC-298), y
     * vuelve a ordenar por siembra si la llave tiene sus dos equipos.
     *
     * @throws IllegalStateException si el ganador anterior no está en la llave siguiente
     */
    static Equipos reemplazar(Equipos siguiente, UUID anteriorId, UUID nuevoId, Map<UUID, Integer> siembras) {
        UUID otro;
        if (anteriorId.equals(siguiente.equipoAId())) {
            otro = siguiente.equipoBId();
        } else if (anteriorId.equals(siguiente.equipoBId())) {
            otro = siguiente.equipoAId();
        } else {
            throw new IllegalStateException("El ganador anterior no está en la llave siguiente");
        }
        return otro == null ? new Equipos(nuevoId, null) : porSiembra(otro, nuevoId, siembras);
    }

    /** A es el de siembra menor (mejor sembrado, local); B, el otro (DEC-293). */
    static Equipos porSiembra(UUID uno, UUID otro, Map<UUID, Integer> siembras) {
        int siembraUno = siembra(uno, siembras);
        int siembraOtro = siembra(otro, siembras);
        return siembraUno < siembraOtro ? new Equipos(uno, otro) : new Equipos(otro, uno);
    }

    private static int siembra(UUID equipoId, Map<UUID, Integer> siembras) {
        Integer siembra = siembras.get(Objects.requireNonNull(equipoId));
        if (siembra == null) {
            throw new IllegalStateException("El equipo " + equipoId + " no está clasificado a la fase");
        }
        return siembra;
    }

    /** Marcador del resultado oficial vigente; los penales son nulos si no hubo. */
    record Marcador(int golesLocal, int golesVisitante, Integer penalesLocal, Integer penalesVisitante) {
    }

    /** Equipos A y B de una llave; cualquiera puede faltar mientras no avanza el ganador anterior. */
    record Equipos(UUID equipoAId, UUID equipoBId) {
    }
}

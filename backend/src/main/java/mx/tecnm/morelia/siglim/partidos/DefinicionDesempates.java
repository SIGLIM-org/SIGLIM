package mx.tecnm.morelia.siglim.partidos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import mx.tecnm.morelia.siglim.temporadas.CriterioDesempate;

/**
 * Explica qué criterio de desempate definió la posición de cada equipo empatado en puntos (F-29:
 * «Definido por enfrentamiento directo»).
 *
 * <p>No ordena la tabla: el orden y la posición siempre salen de {@code calcular_tabla()} (RN-022).
 * Repite su refinamiento para saber en qué paso se separó cada equipo: parte de todos los equipos y,
 * criterio por criterio en el orden configurado, divide cada conjunto de empatados por el valor del
 * criterio. El enfrentamiento directo cuenta solo los partidos entre los equipos que siguen
 * empatados en ese paso, como la función. El nombre del equipo nunca interviene (RF-050).
 *
 * <p>Refs: H-18.1, RF-050, VAL-011, RN-023, DEC-27
 */
final class DefinicionDesempates {

    /** Estadística de un equipo tal como la devuelve {@code calcular_tabla()}. */
    record Estadistica(UUID equipoId, int puntos, int pg, int gf, int gc, int expulsiones) {
    }

    /** Resultado oficial vigente de un partido de la fase regular del grupo. */
    record Enfrentamiento(UUID local, UUID visitante, int golesLocal, int golesVisitante) {
    }

    /** Puntos por resultado de la versión vigente de los parámetros. */
    record Puntuacion(int victoria, int empate, int derrota) {
    }

    private DefinicionDesempates() {
    }

    /**
     * Criterio que separó a cada equipo de los que tenían sus mismos puntos.
     *
     * @param criterios       orden configurado; el primero es {@code PUNTOS}
     * @param puntuacion      puntos por victoria, empate y derrota (para el enfrentamiento directo)
     * @param estadisticas    una por equipo del grupo
     * @param sorteos         lugar de sorteo registrado por equipo (1 = mejor)
     * @param enfrentamientos resultados oficiales de la fase regular del grupo
     * @return solo los equipos que empataron en puntos y luego se separaron; un equipo sin empate o
     *         con un empate que persiste no aparece
     */
    static Map<UUID, CriterioDesempate> calcular(List<CriterioDesempate> criterios, Puntuacion puntuacion,
            List<Estadistica> estadisticas, Map<UUID, Integer> sorteos, List<Enfrentamiento> enfrentamientos) {
        Map<UUID, Estadistica> porEquipo = estadisticas.stream()
                .collect(Collectors.toMap(Estadistica::equipoId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        List<List<UUID>> conjuntos = List.of(new ArrayList<>(porEquipo.keySet()));
        Map<UUID, CriterioDesempate> definido = new HashMap<>();
        for (CriterioDesempate criterio : criterios) {
            List<List<UUID>> siguientes = new ArrayList<>();
            for (List<UUID> empatados : conjuntos) {
                if (empatados.size() < 2) {
                    siguientes.add(empatados);
                    continue;
                }
                Map<UUID, Integer> valores = valores(criterio, empatados, porEquipo, sorteos, enfrentamientos, puntuacion);
                TreeMap<Integer, List<UUID>> particion = new TreeMap<>();
                for (UUID equipo : empatados) {
                    particion.computeIfAbsent(valores.get(equipo), valor -> new ArrayList<>()).add(equipo);
                }
                if (particion.size() > 1 && criterio != CriterioDesempate.PUNTOS) {
                    empatados.forEach(equipo -> definido.put(equipo, criterio));
                }
                siguientes.addAll(particion.descendingMap().values());
            }
            conjuntos = siguientes;
        }
        // Un empate que sobrevive a todos los criterios no lo definió ninguno: espera sorteo.
        conjuntos.stream().filter(empatados -> empatados.size() > 1).flatMap(List::stream).forEach(definido::remove);
        return definido;
    }

    private static Map<UUID, Integer> valores(CriterioDesempate criterio, List<UUID> empatados,
            Map<UUID, Estadistica> porEquipo, Map<UUID, Integer> sorteos, List<Enfrentamiento> enfrentamientos,
            Puntuacion puntuacion) {
        if (criterio == CriterioDesempate.ENFRENTAMIENTO_DIRECTO) {
            return puntosEntreEmpatados(Set.copyOf(empatados), enfrentamientos, puntuacion);
        }
        Map<UUID, Integer> valores = new HashMap<>();
        for (UUID equipo : empatados) {
            Estadistica e = porEquipo.get(equipo);
            valores.put(equipo, switch (criterio) {
                case PUNTOS -> e.puntos();
                case DIFERENCIA_GOLES -> e.gf() - e.gc();
                case GOLES_FAVOR -> e.gf();
                case MENOS_GOLES_CONTRA -> -e.gc();
                case PARTIDOS_GANADOS -> e.pg();
                case MENOS_EXPULSIONES -> -e.expulsiones();
                // Igual que calcular_tabla(): 1000 - lugar; sin sorteo, 0.
                case SORTEO -> sorteos.containsKey(equipo) ? 1000 - sorteos.get(equipo) : 0;
                case ENFRENTAMIENTO_DIRECTO -> throw new IllegalStateException("Se calcula aparte");
            });
        }
        return valores;
    }

    private static Map<UUID, Integer> puntosEntreEmpatados(Set<UUID> empatados, List<Enfrentamiento> enfrentamientos,
            Puntuacion puntuacion) {
        Map<UUID, Integer> puntos = new HashMap<>();
        empatados.forEach(equipo -> puntos.put(equipo, 0));
        for (Enfrentamiento partido : enfrentamientos) {
            if (!empatados.contains(partido.local()) || !empatados.contains(partido.visitante())) {
                continue;
            }
            int comparacion = Integer.compare(partido.golesLocal(), partido.golesVisitante());
            puntos.merge(partido.local(), comparacion > 0 ? puntuacion.victoria()
                    : comparacion == 0 ? puntuacion.empate() : puntuacion.derrota(), Integer::sum);
            puntos.merge(partido.visitante(), comparacion < 0 ? puntuacion.victoria()
                    : comparacion == 0 ? puntuacion.empate() : puntuacion.derrota(), Integer::sum);
        }
        return puntos;
    }
}

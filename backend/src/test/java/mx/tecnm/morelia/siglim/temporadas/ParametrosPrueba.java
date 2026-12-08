package mx.tecnm.morelia.siglim.temporadas;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.temporadas.RegistrarParametrosRequest.CategoriaRequest;

/**
 * Fábrica de cuerpos de {@code POST /temporadas/{id}/parametros} para las pruebas (H-05.2, D11).
 *
 * <p>{@link #juego()} parte de un juego completo y válido; cada prueba cambia solo lo que quiere
 * romper. Las pruebas de integración que necesitan una temporada con parámetros la preparan con
 * {@link #valido()} y {@link ParametrosService}, no con un {@code INSERT} directo.
 */
final class ParametrosPrueba {

    static final String MOTIVO = "Parámetros de prueba de la temporada";

    private ParametrosPrueba() {
    }

    /** Juego completo y válido, con los valores por defecto de la tabla y sin categorías. */
    static RegistrarParametrosRequest valido() {
        return juego().peticion();
    }

    static Juego juego() {
        return new Juego();
    }

    /** Constructor mutable del cuerpo; los campos son públicos para que la prueba sea corta. */
    static final class Juego {
        Integer puntosVictoria = 3;
        Integer puntosEmpate = 1;
        Integer puntosDerrota = 0;
        List<CriterioDesempate> criteriosDesempate = new ArrayList<>(List.of(CriterioDesempate.PUNTOS,
                CriterioDesempate.DIFERENCIA_GOLES, CriterioDesempate.GOLES_FAVOR,
                CriterioDesempate.ENFRENTAMIENTO_DIRECTO, CriterioDesempate.MENOS_EXPULSIONES,
                CriterioDesempate.SORTEO));
        Integer golesDefaultGanador = 3;
        Integer golesDefaultPerdedor = 0;
        Integer plazoValidacionCedulaHoras = 48;
        Integer duracionJuegoMin = 90;
        Integer bloqueCanchaMin = 120;
        Integer clasificadosLiguilla = 8;
        FormatoLiguilla formatoLiguilla = FormatoLiguilla.PARTIDO_UNICO;
        Boolean empateLiguillaPorPenales = true;
        Integer equiposAscienden = 2;
        Integer equiposDescienden = 2;
        Boolean permiteCambioClub = true;
        Integer equiposPorArbitro = 4;
        Integer plazoRecursoDiasHabiles;
        Integer fechasFaseRegular;
        Integer fechasFinalesUnidadDeportiva;
        Integer vueltas;
        LocalTime horaInicioJuego;
        LocalTime horaFinJuego;
        Boolean esDemo;
        List<CategoriaRequest> categorias;
        String motivo = MOTIVO;

        Juego puntos(Integer victoria, Integer empate, Integer derrota) {
            puntosVictoria = victoria;
            puntosEmpate = empate;
            puntosDerrota = derrota;
            return this;
        }

        Juego criterios(CriterioDesempate... criterios) {
            criteriosDesempate = criterios == null ? null : new ArrayList<>(List.of(criterios));
            return this;
        }

        Juego goles(Integer ganador, Integer perdedor) {
            golesDefaultGanador = ganador;
            golesDefaultPerdedor = perdedor;
            return this;
        }

        Juego tiempos(Integer duracion, Integer bloque) {
            duracionJuegoMin = duracion;
            bloqueCanchaMin = bloque;
            return this;
        }

        Juego plazo(Integer horas) {
            plazoValidacionCedulaHoras = horas;
            return this;
        }

        Juego esDemo(Boolean valor) {
            esDemo = valor;
            return this;
        }

        /** Omite {@code equiposPorArbitro} para probar la herencia de la versión vigente (RF-114). */
        Juego sinEquiposPorArbitro() {
            equiposPorArbitro = null;
            return this;
        }

        /** Plazo del recurso (RF-067); {@code null} lo hereda de la vigente. */
        Juego plazoRecurso(Integer dias) {
            plazoRecursoDiasHabiles = dias;
            return this;
        }

        Juego categoria(UUID categoriaId, Integer duracion, Integer bloque) {
            if (categorias == null) {
                categorias = new ArrayList<>();
            }
            categorias.add(new CategoriaRequest(categoriaId, duracion, bloque));
            return this;
        }

        /** Total de fechas de la fase regular y últimas fechas de VAL-027 (RF-120, RN-049). */
        Juego localia(Integer total, Integer finales) {
            fechasFaseRegular = total;
            fechasFinalesUnidadDeportiva = finales;
            return this;
        }

        /** Vueltas del calendario (DEC-174); {@code null} las hereda de la vigente (DEC-194). */
        Juego vueltas(Integer valor) {
            vueltas = valor;
            return this;
        }

        /** Horario de juego (DEC-176); con las dos en {@code null} se hereda de la vigente (DEC-194). */
        Juego horario(LocalTime inicio, LocalTime fin) {
            horaInicioJuego = inicio;
            horaFinJuego = fin;
            return this;
        }

        Juego motivo(String texto) {
            motivo = texto;
            return this;
        }

        RegistrarParametrosRequest peticion() {
            return new RegistrarParametrosRequest(puntosVictoria, puntosEmpate, puntosDerrota,
                    criteriosDesempate == null ? null : List.copyOf(criteriosDesempate), golesDefaultGanador,
                    golesDefaultPerdedor, plazoValidacionCedulaHoras, duracionJuegoMin, bloqueCanchaMin,
                    clasificadosLiguilla, formatoLiguilla, empateLiguillaPorPenales, equiposAscienden,
                    equiposDescienden, permiteCambioClub, equiposPorArbitro, plazoRecursoDiasHabiles, fechasFaseRegular,
                    fechasFinalesUnidadDeportiva, vueltas, horaInicioJuego, horaFinJuego, esDemo,
                    categorias == null ? null : List.copyOf(categorias), motivo);
        }
    }
}

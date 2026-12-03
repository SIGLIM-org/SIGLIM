package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Orden clásico de siembra y enlaces de la llave fija (DEC-293), sobre todos los tamaños admitidos.
 *
 * <p>Refs: B-25.1, RF-078, DEC-293
 */
class SiembraTest {

    static Stream<Integer> tamanos() {
        return Stream.of(2, 4, 8, 16, 32);
    }

    @Test
    @DisplayName("DEC-293: orden de siembra para 2, 4, 8 y 16")
    void ordenesConocidos() {
        assertThat(Siembra.ordenSiembra(2)).containsExactly(1, 2);
        assertThat(Siembra.ordenSiembra(4)).containsExactly(1, 4, 2, 3);
        assertThat(Siembra.ordenSiembra(8)).containsExactly(1, 8, 4, 5, 2, 7, 3, 6);
        assertThat(Siembra.ordenSiembra(16))
                .containsExactly(1, 16, 8, 9, 4, 13, 5, 12, 2, 15, 7, 10, 3, 14, 6, 11);
    }

    @Test
    @DisplayName("DEC-293: con 8, la ronda 1 es 1-8, 4-5, 2-7 y 3-6 con la mejor siembra como equipo A")
    void paresDeOcho() {
        assertThat(Siembra.paresRondaUno(8)).containsExactly(new Siembra.Par(1, 1, 8), new Siembra.Par(2, 4, 5),
                new Siembra.Par(3, 2, 7), new Siembra.Par(4, 3, 6));
    }

    @ParameterizedTest(name = "n = {0}")
    @MethodSource("tamanos")
    @DisplayName("DEC-293: cada siembra aparece una vez, cada llave suma n + 1 y A es la mejor")
    void propiedadesDelOrden(int n) {
        List<Integer> orden = Siembra.ordenSiembra(n);
        assertThat(new HashSet<>(orden)).isEqualTo(Set.copyOf(IntStream.rangeClosed(1, n).boxed().toList()));
        assertThat(Siembra.paresRondaUno(n)).hasSize(n / 2).allSatisfy(par -> {
            assertThat(par.siembraA() + par.siembraB()).isEqualTo(n + 1);
            assertThat(par.siembraA()).isLessThan(par.siembraB());
        });
        assertThat(Siembra.paresRondaUno(n)).extracting(Siembra.Par::orden)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, n / 2).boxed().toList());
    }

    @ParameterizedTest(name = "n = {0}")
    @MethodSource("tamanos")
    @DisplayName("DEC-293: el 1 y el 2 quedan en mitades opuestas y solo se cruzan en la final")
    void unoYDosEnMitadesOpuestas(int n) {
        List<Integer> orden = Siembra.ordenSiembra(n);
        assertThat(orden.indexOf(1)).isLessThan(n / 2);
        assertThat(orden.indexOf(2)).isGreaterThanOrEqualTo(n / 2);
    }

    @ParameterizedTest(name = "n = {0}")
    @MethodSource("tamanos")
    @DisplayName("RF-078: log2(n) rondas, la mitad de llaves en cada una, y cada par de llaves avanza a una")
    void enlacesDeRondas(int n) {
        int rondas = Siembra.rondas(n);
        assertThat(1 << rondas).isEqualTo(n);
        assertThat(Siembra.llavesEnRonda(n, rondas)).as("la final es una sola llave").isEqualTo(1);
        for (int ronda = 1; ronda < rondas; ronda++) {
            int llaves = Siembra.llavesEnRonda(n, ronda);
            assertThat(Siembra.llavesEnRonda(n, ronda + 1)).isEqualTo(llaves / 2);
            for (int orden = 1; orden <= llaves; orden++) {
                int siguiente = Siembra.ordenSiguiente(orden);
                assertThat(siguiente).isBetween(1, llaves / 2);
                assertThat(Siembra.ordenSiguiente(orden % 2 == 1 ? orden + 1 : orden - 1))
                        .as("la llave hermana avanza a la misma").isEqualTo(siguiente);
            }
        }
    }

    @Test
    @DisplayName("RF-078: con 8 la ronda 1 orden 3 avanza a la ronda 2 orden 2, y ésta a la final")
    void enlacesConcretos() {
        assertThat(Siembra.rondas(8)).isEqualTo(3);
        assertThat(Siembra.ordenSiguiente(3)).isEqualTo(2);
        assertThat(Siembra.ordenSiguiente(4)).isEqualTo(2);
        assertThat(Siembra.ordenSiguiente(2)).isEqualTo(1);
        assertThat(Siembra.ordenSiguiente(1)).isEqualTo(1);
    }

    @ParameterizedTest(name = "n = {0}")
    @ValueSource(ints = {0, 1, 3, 6, 12, 64, -2})
    @DisplayName("Un número de clasificados fuera de 2, 4, 8, 16 y 32 es un error")
    void tamanoInvalido(int n) {
        assertThatThrownBy(() -> Siembra.ordenSiembra(n)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Siembra.rondas(n)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Una ronda o un orden fuera de rango es un error")
    void rondaInvalida() {
        assertThatThrownBy(() -> Siembra.llavesEnRonda(8, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Siembra.llavesEnRonda(8, 4)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Siembra.ordenSiguiente(0)).isInstanceOf(IllegalArgumentException.class);
    }
}

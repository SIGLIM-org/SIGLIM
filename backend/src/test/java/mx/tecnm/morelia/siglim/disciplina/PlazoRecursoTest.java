package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Cálculo del plazo del recurso en días hábiles (B-21.1, RF-067, PEN-041). */
class PlazoRecursoTest {

    /** Viernes. */
    private static final LocalDate VIERNES = LocalDate.of(2035, 9, 7);

    @Test
    @DisplayName("RF-067: 3 días hábiles desde un viernes saltan el fin de semana y vencen el miércoles")
    void saltaElFinDeSemana() {
        PlazoRecurso plazo = PlazoRecurso.desde(VIERNES, 3, true);

        assertThat(plazo.fechaLimite()).isEqualTo(LocalDate.of(2035, 9, 12));
        assertThat(plazo.diasHabiles()).isEqualTo(3);
        assertThat(plazo.noOficial()).isTrue();
    }

    @Test
    @DisplayName("RF-067: una resolución del sábado empieza a contar el lunes")
    void resolucionEnFinDeSemana() {
        assertThat(PlazoRecurso.desde(VIERNES.plusDays(1), 1, false).fechaLimite()).isEqualTo(LocalDate.of(2035, 9, 10));
    }

    @Test
    @DisplayName("RF-067: se admite durante todo el último día y vence al día siguiente")
    void vencimiento() {
        PlazoRecurso plazo = PlazoRecurso.desde(VIERNES, 3, true);

        assertThat(plazo.vencidoEn(VIERNES)).isFalse();
        assertThat(plazo.vencidoEn(plazo.fechaLimite())).isFalse();
        assertThat(plazo.vencidoEn(plazo.fechaLimite().plusDays(1))).isTrue();
    }

    @Test
    @DisplayName("UI-017: los días hábiles restantes cuentan hoy y el último día, y valen 0 al vencer")
    void diasHabilesRestantes() {
        PlazoRecurso plazo = PlazoRecurso.desde(VIERNES, 3, true);

        assertThat(plazo.diasHabilesRestantesEn(VIERNES)).isEqualTo(3);
        assertThat(plazo.diasHabilesRestantesEn(VIERNES.plusDays(1))).isEqualTo(3);
        assertThat(plazo.diasHabilesRestantesEn(plazo.fechaLimite())).isEqualTo(1);
        assertThat(plazo.diasHabilesRestantesEn(plazo.fechaLimite().plusDays(1))).isZero();
    }

    @Test
    @DisplayName("RF-067: un plazo de cero días no es válido")
    void plazoInvalido() {
        assertThatThrownBy(() -> PlazoRecurso.desde(VIERNES, 0, true)).isInstanceOf(IllegalArgumentException.class);
    }
}

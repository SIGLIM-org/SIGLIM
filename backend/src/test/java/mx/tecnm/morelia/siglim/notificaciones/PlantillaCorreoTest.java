package mx.tecnm.morelia.siglim.notificaciones;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Plantillas del correo de los avisos (B-32.2, DEC-269). */
class PlantillaCorreoTest {

    private static final String ENLACE = "https://siglim.test/app/partidos/p-1/validacion";

    @Test
    @DisplayName("DEC-269: cada evento de aviso tiene su plantilla")
    void todosLosEventos() {
        assertThat(Arrays.stream(EventoAviso.values()).map(PlantillaCorreo::de))
                .doesNotContainNull()
                .hasSize(EventoAviso.values().length)
                .doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("RF-143 · DEC-269: saludo, texto del aviso, acción del trámite con su enlace absoluto y pie, en ese orden")
    void forma() {
        String cuerpo = PlantillaCorreo.de(EventoAviso.CEDULA_PENDIENTE)
                .cuerpo("La cédula de Halcones vs Toros (jornada 1) espera tu validación.", ENLACE);

        assertThat(cuerpo).isEqualTo("""
                Hola:

                La cédula de Halcones vs Toros (jornada 1) espera tu validación.

                Valida la cédula en SIGLIM:
                %s

                --
                %s
                """.formatted(ENLACE, PlantillaCorreo.PIE));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(EventoAviso.class)
    @DisplayName("RNF-012 · DEC-269: la plantilla solo agrega texto fijo: ni nombres ni datos de la persona")
    void sinDatosPersonales(EventoAviso evento) {
        PlantillaCorreo plantilla = PlantillaCorreo.de(evento);
        String cuerpo = plantilla.cuerpo("Texto", ENLACE);

        assertThat(cuerpo).startsWith("Hola:\n\nTexto\n\n").contains("SIGLIM:\n" + ENLACE + "\n")
                .doesNotContain("@").doesNotContain("{");
    }

    @Test
    @DisplayName("ADR-0010 §6: asunto «SIGLIM · título» dentro de 200 caracteres")
    void asunto() {
        PlantillaCorreo plantilla = PlantillaCorreo.de(EventoAviso.CEDULA_DEVUELTA);

        assertThat(plantilla.asunto("Cédula devuelta")).isEqualTo("SIGLIM · Cédula devuelta");
        assertThat(plantilla.asunto("x".repeat(300))).hasSize(PlantillaCorreo.LARGO_ASUNTO);
    }
}

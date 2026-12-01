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
    @DisplayName("RNF-012 · DEC-269: fuera del texto del aviso y del enlace, el cuerpo es texto fijo de la plantilla")
    void soloTextoFijo(EventoAviso evento) {
        PlantillaCorreo plantilla = PlantillaCorreo.de(evento);
        String primero = plantilla.cuerpo("Aviso uno", "https://uno.test/app/a")
                .replace("Aviso uno", "<texto>").replace("https://uno.test/app/a", "<enlace>");
        String segundo = plantilla.cuerpo("Otro aviso distinto", "https://dos.test/app/b?x=1")
                .replace("Otro aviso distinto", "<texto>").replace("https://dos.test/app/b?x=1", "<enlace>");

        assertThat(primero).isEqualTo(segundo)
                .startsWith("Hola:\n\n<texto>\n\n")
                .contains(" en SIGLIM:\n<enlace>\n\n--\n")
                .endsWith(PlantillaCorreo.PIE + "\n");
    }

    @Test
    @DisplayName("ADR-0010 §6: asunto «SIGLIM · título» dentro de 200 caracteres")
    void asunto() {
        PlantillaCorreo plantilla = PlantillaCorreo.de(EventoAviso.CEDULA_DEVUELTA);

        assertThat(plantilla.asunto("Cédula devuelta")).isEqualTo("SIGLIM · Cédula devuelta");
        assertThat(plantilla.asunto("x".repeat(300))).hasSize(PlantillaCorreo.LARGO_ASUNTO);
    }
}

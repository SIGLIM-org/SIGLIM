package mx.tecnm.morelia.siglim.portal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Resumen de un comunicado del portal (DEC-277): hasta 200 caracteres del cuerpo, «…» incluida, sin
 * partir palabras.
 *
 * <p>Refs: B-26.1, RF-086, DEC-277
 */
class ResumenComunicadoTest {

    @Test
    @DisplayName("DEC-277: un cuerpo corto queda igual, con los espacios y saltos de línea juntados en uno")
    void cuerpoCorto() {
        assertThat(PortalService.resumen("  Se suspende\n\nla jornada   por lluvia. ")).isEqualTo(
                "Se suspende la jornada por lluvia.");
    }

    @Test
    @DisplayName("DEC-277: un cuerpo de exactamente 200 caracteres no se recorta")
    void exactamenteElLimite() {
        String cuerpo = "a".repeat(200);

        assertThat(PortalService.resumen(cuerpo)).isEqualTo(cuerpo);
    }

    @Test
    @DisplayName("DEC-277: un cuerpo largo se corta en el último espacio, con «…» y sin pasar de 200 caracteres")
    void cuerpoLargoNoPartePalabras() {
        String cuerpo = "palabra ".repeat(40);   // 320 caracteres

        String resumen = PortalService.resumen(cuerpo);

        assertThat(resumen).hasSizeLessThanOrEqualTo(PortalService.LARGO_RESUMEN).endsWith("palabra…");
        assertThat(resumen.substring(0, resumen.length() - 1).split(" ")).containsOnly("palabra");
    }

    @Test
    @DisplayName("DEC-277: si la palabra termina justo en el límite, se conserva completa")
    void palabraQueTerminaEnElLimite() {
        String cuerpo = "x".repeat(199) + " siguiente";

        assertThat(PortalService.resumen(cuerpo)).isEqualTo("x".repeat(199) + "…");
    }

    @Test
    @DisplayName("DEC-277: una sola palabra más larga que el límite se corta en 199 caracteres más «…»")
    void palabraDemasiadoLarga() {
        assertThat(PortalService.resumen("z".repeat(300))).isEqualTo("z".repeat(199) + "…");
    }
}

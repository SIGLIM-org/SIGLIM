package mx.tecnm.morelia.siglim.disciplina;

import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * Plazo para interponer un recurso de inconformidad, en días hábiles contados desde el día siguiente a la
 * resolución impugnada (RF-067). El número de días es un parámetro de la temporada ({@code
 * plazo_recurso_dias_habiles}, 3 [DEMO]) porque el reglamento aún no lo fija (PEN-041).
 *
 * <p>[PROPUESTA] Días hábiles son de lunes a viernes; los días inhábiles oficiales no se modelan. El recurso
 * se admite durante todo el último día hábil, en la zona de la Liga.
 *
 * <p>Refs: B-21.1, B-21.2, RF-067, PEN-041, DEC-71
 *
 * @param diasHabiles días hábiles del plazo, mayor que cero
 * @param fechaLimite último día en que se admite el recurso
 * @param noOficial   si el plazo viene de parámetros de demostración y la interfaz lo rotula «No oficial»
 */
public record PlazoRecurso(int diasHabiles, LocalDate fechaLimite, boolean noOficial) {

    /** Plazo que vence {@code diasHabiles} días hábiles después de la fecha de la resolución. */
    static PlazoRecurso desde(LocalDate fechaResolucion, int diasHabiles, boolean noOficial) {
        if (diasHabiles < 1) {
            throw new IllegalArgumentException("El plazo del recurso es de al menos un día hábil.");
        }
        LocalDate fecha = fechaResolucion;
        int contados = 0;
        while (contados < diasHabiles) {
            fecha = fecha.plusDays(1);
            if (fecha.getDayOfWeek() != DayOfWeek.SATURDAY && fecha.getDayOfWeek() != DayOfWeek.SUNDAY) {
                contados++;
            }
        }
        return new PlazoRecurso(diasHabiles, fecha, noOficial);
    }

    /** Si {@code hoy} ya pasó el último día del plazo. */
    boolean vencidoEn(LocalDate hoy) {
        return hoy.isAfter(fechaLimite);
    }

    /**
     * Días hábiles que le quedan al plazo contando {@code hoy} si es hábil y el último día, sin pasar de
     * {@code diasHabiles} (el día de la resolución aún no cuenta); {@code 0} si ya venció. Es lo que la
     * pantalla de recursos muestra como plazo restante (UI-017, B-21.2).
     */
    int diasHabilesRestantesEn(LocalDate hoy) {
        int restantes = 0;
        for (LocalDate fecha = hoy; !fecha.isAfter(fechaLimite); fecha = fecha.plusDays(1)) {
            if (fecha.getDayOfWeek() != DayOfWeek.SATURDAY && fecha.getDayOfWeek() != DayOfWeek.SUNDAY) {
                restantes++;
            }
        }
        return Math.min(restantes, diasHabiles);
    }
}

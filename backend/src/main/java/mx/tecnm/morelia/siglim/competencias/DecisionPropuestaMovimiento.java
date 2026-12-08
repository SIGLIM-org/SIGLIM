package mx.tecnm.morelia.siglim.competencias;

/**
 * Dictamen del Presidente sobre una propuesta de ascensos y descensos (RF-074, RN-035, DEC-314).
 *
 * <ul>
 *   <li>{@link #VALIDADA}: acepta la propuesta tal como se generó.</li>
 *   <li>{@link #OBSERVADA}: la rechaza con observaciones; el Programador puede generar otra.</li>
 * </ul>
 *
 * <p>Refs: B-24.1, RF-074
 */
public enum DecisionPropuestaMovimiento {

    VALIDADA,
    OBSERVADA;

    /** Estado al que lleva el dictamen. */
    EstadoPropuestaMovimiento estado() {
        return EstadoPropuestaMovimiento.valueOf(name());
    }
}

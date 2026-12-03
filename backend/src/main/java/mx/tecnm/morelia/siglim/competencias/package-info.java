/**
 * M-10 Competencias y fases finales.
 *
 * <p>Liguilla, llaves, ascensos y descensos. {@code LiguillaService} consulta y genera la liguilla de un
 * grupo (B-25.1): clasifica con la tabla de {@code partidos.TablaPosicionesService} y arma la llave fija
 * con el orden clásico de siembra de {@code Siembra} (DEC-293), una clase pura sin Spring.
 *
 * <p>Nivel 9 de dependencias (ADR-0006): solo puede usar los paquetes de los niveles 0 a 8. Si
 * necesita información de un módulo de nivel superior, lo hace con una interfaz definida en este
 * paquete o con un evento de dominio en {@code eventos}.
 */
package mx.tecnm.morelia.siglim.competencias;

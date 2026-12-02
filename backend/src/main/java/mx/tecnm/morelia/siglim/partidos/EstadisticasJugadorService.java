package mx.tecnm.morelia.siglim.partidos;

import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Estadísticas de jugador del grupo dentro de la aplicación (M-08.5, B-17.1, RF-054).
 *
 * <ul>
 *   <li><b>Cálculo (DEC-272).</b> Partidos jugados (titular, o suplente que entró), goles, autogoles aparte y
 *       tarjetas amarillas y rojas de cada jugador con el equipo de su alineación, desde las cédulas
 *       {@code APROBADA} de partidos {@code FINALIZADO} de la fase regular del grupo. Se calcula en cada
 *       consulta con {@code v_estadisticas_jugador}; no se guarda.</li>
 *   <li><b>Acceso (ADR-0007).</b> {@code partidos.partido:CONSULTAR} con su ámbito; el grupo se ve con la misma
 *       regla que la tabla (H-18.1) y, fuera de alcance o de otra liga, responde {@code 404}. Las filas se
 *       acotan además al ámbito: un club ve a los jugadores alineados con sus equipos y el ámbito propio solo
 *       a sí mismo o a un menor bajo su tutela, porque son datos personales (RNF-012).</li>
 *   <li><b>Orden de errores.</b> {@code 400 VALIDACION} (página) → {@code 403 VAL-015} → {@code 404}.</li>
 * </ul>
 *
 * <p>Refs: B-17.1, RF-054, RF-055, RNF-012, DEC-272, ADR-0007
 */
@Service
public class EstadisticasJugadorService {

    static final String CONSULTAR = TablaPosicionesService.CONSULTAR;
    static final int TAMANO_MAXIMO = 100;

    private final EstadisticasJugadorRepository estadisticas;
    private final TablaPosicionesRepository grupos;
    private final Autorizacion autorizacion;
    private final UUID ligaId;

    EstadisticasJugadorService(EstadisticasJugadorRepository estadisticas, TablaPosicionesRepository grupos,
            Autorizacion autorizacion, SiglimPropiedades propiedades) {
        this.estadisticas = estadisticas;
        this.grupos = grupos;
        this.autorizacion = autorizacion;
        this.ligaId = propiedades.ligaId();
    }

    /**
     * Página de estadísticas de los jugadores del grupo visibles para la sesión.
     *
     * @throws ReglaNegocioException        400 si la página o el tamaño no son válidos; 403 sin el permiso
     * @throws RecursoNoEncontradoException si el grupo no existe, es de otra liga o queda fuera del ámbito
     */
    @Transactional(readOnly = true)
    public Pagina<EstadisticaJugadorDto> listar(UUID grupoId, int pagina, int tamano) {
        if (pagina < 0 || tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION,
                    "La página empieza en 0 y el tamaño va de 1 a " + TAMANO_MAXIMO + ".");
        }
        AlcanceAutorizacion alcance = autorizacion.alcance(CONSULTAR);
        grupos.buscarVisible(ligaId, grupoId, alcance)
                .orElseThrow(() -> new RecursoNoEncontradoException("Grupo " + grupoId));
        return Pagina.de(estadisticas.listar(ligaId, grupoId, alcance, pagina, tamano), pagina, tamano,
                estadisticas.contar(ligaId, grupoId, alcance));
    }
}

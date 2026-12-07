package mx.tecnm.morelia.siglim.partidos;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.DefinicionDesempates.Estadistica;
import mx.tecnm.morelia.siglim.partidos.DefinicionDesempates.Puntuacion;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.EmpatePendienteDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.FilaTablaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.IndicadoresDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.ParametrosTablaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesRepository.FilaCalculada;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesRepository.GrupoTabla;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesRepository.ParametrosVigentes;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import mx.tecnm.morelia.siglim.temporadas.CriterioDesempate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tabla de posiciones interna del grupo y sorteo de los empates que persisten (M-08.5, H-18.1).
 *
 * <ul>
 *   <li><b>Consulta (RF-049, RF-053, RN-022).</b> {@code GET /grupos/{id}/tabla} con
 *       {@code partidos.partido:CONSULTAR} acotado por su ámbito (ADR-0007); un grupo fuera de alcance
 *       o de otra liga responde {@code 404}. Las filas son las de {@code calcular_tabla()} con la
 *       versión vigente de los parámetros, que viaja en la respuesta con {@code esDemo} para rotular
 *       «No oficial» los valores de demostración (DEC-65, DEC-72). La tabla vigente no se guarda;
 *       la foto de cada jornada cerrada vive en {@link TablaHistorialService} (RF-051).</li>
 *   <li><b>Desempates (RF-050, VAL-011, RN-023).</b> El orden y la posición son siempre los de la
 *       función, que aplica los criterios configurados y nunca el nombre del equipo; un empate total
 *       comparte posición. Cada fila trae {@code definidoPor}, el criterio que la separó de los
 *       equipos con sus mismos puntos ({@link DefinicionDesempates}).</li>
 *   <li><b>Dato oficial e indicador calculado (RF-055).</b> PJ a puntos y expulsiones salen de
 *       resultados y cédulas oficiales; lo derivado (efectividad) va aparte en {@code indicadores}.</li>
 *   <li><b>Empates pendientes y sorteo (DEC-27).</b> Un grupo de equipos que comparte posición
 *       después de todos los criterios, con al menos un partido jugado cada uno <b>[PROPUESTA]</b>,
 *       es un empate pendiente. {@code POST /grupos/{id}/sorteos} con {@code partidos.sorteo:REGISTRAR}
 *       (Presidente) registra el orden del sorteo de <b>todos</b> los equipos de uno de esos empates,
 *       con motivo de 10 a 500 caracteres ({@code 400 RN-021}). Si los equipos no forman exactamente un
 *       empate pendiente, responde {@code 409 VAL-011}; si {@code SORTEO} no está entre los criterios
 *       vigentes, {@code 409 RF-050}, porque el sorteo no cambiaría la tabla. Audita
 *       {@code REGISTRAR_SORTEO} en M-08 con el motivo y el orden (RF-093) y responde la tabla ya
 *       resuelta.</li>
 * </ul>
 *
 * <p>Refs: H-18.1, RF-049, RF-050, RF-053, RF-055, RF-093, VAL-011, RN-022, RN-023, DEC-27, ADR-0007
 */
@Service
public class TablaPosicionesService {

    static final String CONSULTAR = "partidos.partido:CONSULTAR";
    static final String REGISTRAR_SORTEO = "partidos.sorteo:REGISTRAR";
    private static final String MODULO = "M-08";
    private static final String ACCION_AUDITORIA = "REGISTRAR_SORTEO";
    /** [PROPUESTA] Igual que las demás operaciones con motivo del sistema (RN-021). */
    static final int MINIMO_MOTIVO = 10;
    static final int MAXIMO_MOTIVO = 500;

    private final TablaPosicionesRepository tablas;
    private final Autorizacion autorizacion;
    private final AuditoriaService auditoria;
    private final UUID ligaId;

    TablaPosicionesService(TablaPosicionesRepository tablas, Autorizacion autorizacion, AuditoriaService auditoria,
            SiglimPropiedades propiedades) {
        this.tablas = tablas;
        this.autorizacion = autorizacion;
        this.auditoria = auditoria;
        this.ligaId = propiedades.ligaId();
    }

    /** Tabla calculada del grupo con los parámetros vigentes y sus empates (RF-049, RF-050, RF-053). */
    @Transactional(readOnly = true)
    public TablaPosicionesDto consultar(UUID grupoId) {
        AlcanceAutorizacion alcance = autorizacion.alcance(CONSULTAR);
        GrupoTabla grupo = tablas.buscarVisible(ligaId, grupoId, alcance)
                .orElseThrow(() -> new RecursoNoEncontradoException("Grupo " + grupoId));
        return armar(grupo);
    }

    /**
     * Tabla calculada de un grupo de la liga sin autorización: la foto de RF-051 la genera el sistema
     * al cerrar la jornada, dentro de la transacción de la aprobación de la cédula (ADR-0006).
     */
    TablaPosicionesDto tablaParaHistorial(UUID grupoId) {
        return tablaDelGrupo(grupoId);
    }

    /**
     * Tabla calculada de un grupo de la liga <b>sin autorización</b>, para uso del sistema desde otro
     * módulo: la liguilla (M-10, B-25.1) clasifica con ella después de exigir su propio permiso. Se
     * llama dentro de la transacción de quien la usa; {@code 404} si el grupo no existe o es de otra
     * liga. Es la misma tabla de {@link #consultar(UUID)}: {@code calcular_tabla()} con la versión
     * vigente de los parámetros y los sorteos registrados.
     */
    public TablaPosicionesDto tablaDelGrupo(UUID grupoId) {
        GrupoTabla grupo = tablas.buscarEnLiga(ligaId, grupoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Grupo " + grupoId));
        return armar(grupo);
    }

    /** Si el grupo cae en el ámbito ya calculado de {@code partidos.partido:CONSULTAR}. */
    boolean grupoVisible(UUID grupoId, AlcanceAutorizacion alcance) {
        return tablas.buscarVisible(ligaId, grupoId, alcance).isPresent();
    }

    /**
     * Registra el sorteo de un empate persistente (DEC-27) y devuelve la tabla que ya lo aplica.
     *
     * @param peticion todos los equipos del empate, del mejor al peor lugar, y el motivo
     */
    @Transactional
    public TablaPosicionesDto registrarSorteo(UUID grupoId, RegistrarSorteoRequest peticion) {
        autorizacion.exigir(REGISTRAR_SORTEO, ObjetivoAutorizacion.deLiga());
        validarPeticion(peticion);
        GrupoTabla grupo = tablas.bloquear(ligaId, grupoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Grupo " + grupoId));
        TablaPosicionesDto actual = armar(grupo);
        if (actual.parametros() == null || !actual.parametros().admiteSorteo()) {
            throw ReglaNegocioException.conflicto("RF-050", "Los criterios de desempate vigentes de la temporada no "
                    + "incluyen el sorteo: registrarlo no cambiaría la tabla. Agrega el sorteo como último criterio "
                    + "en los parámetros de la temporada.");
        }
        Set<UUID> pedidos = Set.copyOf(peticion.equipos());
        EmpatePendienteDto empate = actual.empatesPendientes().stream()
                .filter(pendiente -> Set.copyOf(pendiente.equipoIds()).equals(pedidos))
                .findFirst()
                .orElseThrow(() -> ReglaNegocioException.conflicto("VAL-011", "Esos equipos no forman un empate que "
                                + "siga después de todos los criterios de desempate. Indica todos los equipos de uno de "
                                + "los empates pendientes de la tabla.")
                        .con("empatesPendientes", actual.empatesPendientes()));
        int ultimo = tablas.ultimoOrdenSorteo(grupoId);
        UUID perfil = UsuarioActual.idRequerido();
        List<String> orden = new ArrayList<>();
        for (int i = 0; i < peticion.equipos().size(); i++) {
            UUID equipo = peticion.equipos().get(i);
            tablas.insertarSorteo(grupoId, equipo, ultimo + i + 1, perfil);
            orden.add(equipo.toString());
        }
        String motivo = peticion.motivo().strip();
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("posicion", empate.posicion());
        detalle.put("equipos", orden);
        detalle.put("versionParametros", actual.parametros().version());
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, ACCION_AUDITORIA, "sorteos_desempate",
                grupoId.toString(), motivo, detalle));
        return armar(grupo);
    }

    private static void validarPeticion(RegistrarSorteoRequest peticion) {
        List<UUID> equipos = peticion == null ? null : peticion.equipos();
        if (equipos == null || equipos.size() < 2 || equipos.stream().anyMatch(Objects::isNull)) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION,
                    "Indica en orden todos los equipos empatados: al menos dos.");
        }
        if (new HashSet<>(equipos).size() != equipos.size()) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION,
                    "Cada equipo aparece una sola vez en el orden del sorteo.");
        }
        String motivo = peticion.motivo() == null ? "" : peticion.motivo().strip();
        if (motivo.length() < MINIMO_MOTIVO || motivo.length() > MAXIMO_MOTIVO) {
            throw ReglaNegocioException.invalida("RN-021", "Explica el motivo del sorteo con " + MINIMO_MOTIVO + " a "
                    + MAXIMO_MOTIVO + " caracteres: queda en la auditoría.");
        }
    }

    private TablaPosicionesDto armar(GrupoTabla grupo) {
        UUID grupoId = grupo.grupo().id();
        ParametrosVigentes parametros = tablas.parametros(grupoId).orElse(null);
        if (parametros == null) {
            return new TablaPosicionesDto(grupo.grupo(), grupo.temporada(), grupo.categoria(), null, List.of(), List.of());
        }
        List<FilaCalculada> calculadas = tablas.calcularTabla(grupoId);
        Map<UUID, Integer> sorteos = tablas.sorteos(grupoId);
        Map<UUID, CriterioDesempate> definidos = DefinicionDesempates.calcular(parametros.criterios(),
                new Puntuacion(parametros.puntosVictoria(), parametros.puntosEmpate(), parametros.puntosDerrota()),
                calculadas.stream().map(f -> new Estadistica(f.equipo().id(), f.puntos(), f.pg(), f.gf(), f.gc(),
                        f.expulsiones())).toList(),
                sorteos, tablas.enfrentamientos(grupoId));
        List<FilaTablaDto> filas = calculadas.stream()
                .map(f -> new FilaTablaDto(f.posicion(), f.equipo(), f.pj(), f.pg(), f.pe(), f.pp(), f.gf(), f.gc(),
                        f.dg(), f.puntos(), f.expulsiones(), definidos.get(f.equipo().id()),
                        sorteos.get(f.equipo().id()),
                        new IndicadoresDto(efectividad(f.puntos(), f.pj(), parametros.puntosVictoria()))))
                .toList();
        ParametrosTablaDto resumen = new ParametrosTablaDto(parametros.version(), parametros.esDemo(),
                parametros.puntosVictoria(), parametros.puntosEmpate(), parametros.puntosDerrota(),
                parametros.criterios(), parametros.criterios().contains(CriterioDesempate.SORTEO));
        return new TablaPosicionesDto(grupo.grupo(), grupo.temporada(), grupo.categoria(), resumen, filas,
                empatesPendientes(calculadas));
    }

    /**
     * Posiciones compartidas por dos o más equipos que ya jugaron <b>[PROPUESTA]</b>: al inicio de la
     * temporada todos empatan sin partidos y no hay nada que sortear.
     */
    private static List<EmpatePendienteDto> empatesPendientes(List<FilaCalculada> filas) {
        Map<Integer, List<FilaCalculada>> porPosicion = new LinkedHashMap<>();
        filas.forEach(fila -> porPosicion.computeIfAbsent(fila.posicion(), posicion -> new ArrayList<>()).add(fila));
        return porPosicion.entrySet().stream()
                .filter(entrada -> entrada.getValue().size() > 1)
                .filter(entrada -> entrada.getValue().stream().allMatch(fila -> fila.pj() > 0))
                .map(entrada -> new EmpatePendienteDto(entrada.getKey(),
                        entrada.getValue().stream().map(FilaCalculada::equipo).toList()))
                .toList();
    }

    /**
     * Porcentaje de los puntos posibles obtenidos, con un decimal; {@code null} sin partidos jugados
     * <b>[PROPUESTA]</b>. Es un indicador calculado, no un dato oficial (RF-055).
     */
    static BigDecimal efectividad(int puntos, int pj, int puntosVictoria) {
        if (pj == 0 || puntosVictoria == 0) {
            return null;
        }
        return BigDecimal.valueOf(puntos * 100L)
                .divide(BigDecimal.valueOf((long) pj * puntosVictoria), 1, RoundingMode.HALF_UP);
    }
}

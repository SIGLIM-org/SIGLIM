package mx.tecnm.morelia.siglim.partidos;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.ConsultaResoluciones.ResolucionDeCorreccion;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ResultadoDto;
import mx.tecnm.morelia.siglim.partidos.PartidosRepository.DatosPartido;
import mx.tecnm.morelia.siglim.partidos.eventos.ResultadoCorregido;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Versiones del resultado oficial y su corrección por resolución (M-08, H-28.1).
 *
 * <ul>
 *   <li><b>Consulta (RF-052).</b> {@code GET /partidos/{id}/resultados} con
 *       {@code partidos.partido:CONSULTAR} y el ámbito del partido (ADR-0007): fuera de alcance,
 *       {@code 404}. De la versión más reciente a la más antigua; solo una es vigente.</li>
 *   <li><b>Corrección (RF-052, RN-024).</b> {@code POST /partidos/{id}/resultados} con
 *       {@code disciplina.expediente:RESOLVER} de liga: quien resuelve expedientes ejecuta la corrección
 *       que su resolución ordena <b>[PROPUESTA]</b> (DEC-290). Inserta una versión nueva con
 *       {@code origen = RESOLUCION}; el trigger {@code tg_resultados_version} la numera, la deja vigente y
 *       conserva la anterior. La tabla la recalcula {@code calcular_tabla()} con la vigente (RN-022); las
 *       fotos por jornada ya guardadas no cambian (DEC-274).</li>
 *   <li><b>Resolución (VAL-010).</b> Sin {@code resolucionId}, con una que no existe en la liga, de otra
 *       temporada que la del partido o resuelta sin sanción: {@code 403 VAL-010} <b>[PROPUESTA]</b>
 *       (DEC-290). Una resolución de la temporada puede corregir varios partidos (efecto retroactivo,
 *       DEC-24, DEC-32).</li>
 *   <li><b>Orden de errores.</b> {@code 403 VAL-015} → {@code 400 VALIDACION} (marcador) o
 *       {@code 400 RN-021} (motivo de 10 a 500 caracteres) → {@code 422 RF-047} penales sin empate →
 *       {@code 404} partido → {@code 422 RF-047} empate sin penales en un partido de llave de la liguilla
 *       (B-25.2, DEC-298; necesita el partido, así que va justo después de encontrarlo y bloquearlo) →
 *       {@code 403 VAL-010} → {@code 409 RF-052} si el partido no tiene resultado oficial o si la
 *       corrección es igual a la versión vigente <b>[PROPUESTA]</b>.</li>
 *   <li><b>Evento (ADR-0006).</b> Después de insertar y auditar publica {@link ResultadoCorregido} en la
 *       misma transacción; el avance de la liguilla ({@code competencias}, B-25.2) lo escucha y, si la
 *       corrección cambia el ganador de una llave cuya siguiente ronda ya tiene partido, responde
 *       {@code 409 RF-080} y la corrección se revierte (DEC-298).</li>
 *   <li><b>Auditoría (RF-093).</b> {@code CORREGIR_RESULTADO} en M-08 con la resolución, el folio y los
 *       marcadores anterior y nuevo; el motivo de la operación queda fijado para los triggers.</li>
 * </ul>
 *
 * <p>Refs: H-28.1, B-25.2, RF-047, RF-052, RF-080, RF-093, RN-022, RN-024, VAL-010, VAL-015, DEC-24, DEC-32,
 * DEC-274, DEC-290, DEC-298, ADR-0006, ADR-0007
 */
@Service
public class ResultadosService {

    static final String CORREGIR = "disciplina.expediente:RESOLVER";
    private static final String MODULO = "M-08";
    private static final String ACCION_AUDITORIA = "CORREGIR_RESULTADO";
    private static final int GOLES_MAXIMOS = 99;

    private final PartidosRepository partidos;
    private final ResultadosRepository resultados;
    private final ConsultaResoluciones resoluciones;
    private final Autorizacion autorizacion;
    private final AuditoriaService auditoria;
    private final MotivoOperacion motivoOperacion;
    private final ApplicationEventPublisher eventos;
    private final UUID ligaId;

    ResultadosService(PartidosRepository partidos, ResultadosRepository resultados, ConsultaResoluciones resoluciones,
            Autorizacion autorizacion, AuditoriaService auditoria, MotivoOperacion motivoOperacion,
            ApplicationEventPublisher eventos, SiglimPropiedades propiedades) {
        this.partidos = partidos;
        this.resultados = resultados;
        this.resoluciones = resoluciones;
        this.autorizacion = autorizacion;
        this.auditoria = auditoria;
        this.motivoOperacion = motivoOperacion;
        this.eventos = eventos;
        this.ligaId = propiedades.ligaId();
    }

    /** Versiones del resultado oficial del partido, de la más reciente a la más antigua (RF-052). */
    @Transactional(readOnly = true)
    public List<ResultadoVersionDto> versiones(UUID partidoId) {
        partidos.buscarVisible(ligaId, partidoId, autorizacion.alcance(PartidosService.CONSULTAR))
                .orElseThrow(() -> new RecursoNoEncontradoException("Partido " + partidoId));
        return conFolios(resultados.versiones(partidoId));
    }

    /**
     * Corrige el resultado oficial por resolución: versión nueva vigente, la anterior se conserva
     * (RF-052, RN-024, VAL-010).
     *
     * @return las versiones del partido, ya con la nueva como vigente
     */
    @Transactional
    public List<ResultadoVersionDto> corregir(UUID partidoId, CorregirResultadoRequest peticion) {
        autorizacion.exigir(CORREGIR, ObjetivoAutorizacion.deLiga());
        validarPeticion(peticion);
        DatosPartido partido = partidos.bloquear(ligaId, partidoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Partido " + partidoId));
        if (peticion.golesLocal().equals(peticion.golesVisitante())
                && (peticion.penalesLocal() == null || peticion.penalesLocal().equals(peticion.penalesVisitante()))
                && partidos.partidoDeLlave(partidoId)) {
            // [PROPUESTA] DEC-298: sin ganador la llave no se decide; los penales empatados tampoco deciden.
            throw ReglaNegocioException.noProcesable("RF-047", peticion.penalesLocal() == null
                    ? "En la liguilla un empate se define por penales: captúralos en el resultado corregido."
                    : "En la liguilla los penales deben dar un ganador: corrige los penales del resultado.");
        }
        ResolucionDeCorreccion resolucion = resolucionValida(peticion.resolucionId(), partido);
        ResultadoDto anterior = partidos.resultadoVigente(partidoId)
                .orElseThrow(() -> ReglaNegocioException.conflicto("RF-052",
                        "El partido todavía no tiene resultado oficial: se oficializa al aprobar su cédula y solo "
                                + "después se puede corregir."));
        boolean porDefault = Boolean.TRUE.equals(peticion.porDefault());
        if (igualAlVigente(anterior, peticion, porDefault)) {
            // [PROPUESTA] DEC-290: una versión idéntica no corrige nada y solo ensuciaría el historial.
            throw ReglaNegocioException.conflicto("RF-052",
                    "El resultado corregido es igual a la versión vigente " + anterior.version() + ": no hay nada "
                            + "que corregir.").con("versionVigente", anterior.version());
        }
        String motivo = peticion.motivo().strip();
        motivoOperacion.fijar(motivo);
        UUID nuevo = resultados.insertarDeResolucion(partidoId, resolucion.id(), peticion.golesLocal(),
                peticion.golesVisitante(), peticion.penalesLocal(), peticion.penalesVisitante(), porDefault, motivo,
                UsuarioActual.idRequerido());
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, ACCION_AUDITORIA, "resultados", nuevo.toString(),
                motivo, detalleAuditoria(partidoId, resolucion, anterior, peticion, porDefault)));
        eventos.publishEvent(new ResultadoCorregido(ligaId, partidoId, nuevo));
        return conFolios(resultados.versiones(partidoId));
    }

    private ResolucionDeCorreccion resolucionValida(UUID resolucionId, DatosPartido partido) {
        if (resolucionId == null) {
            throw ReglaNegocioException.prohibida("VAL-010",
                    "Un resultado oficial solo se corrige con la resolución disciplinaria que lo ordena.");
        }
        ResolucionDeCorreccion resolucion = resoluciones.buscar(resolucionId)
                .orElseThrow(() -> ReglaNegocioException.prohibida("VAL-010",
                        "La resolución indicada no existe en la liga: un resultado oficial solo se corrige con la "
                                + "resolución que lo ordena.").con("resolucionId", resolucionId));
        if (!resolucion.temporadaId().equals(partido.temporada().id())) {
            throw ReglaNegocioException.prohibida("VAL-010",
                    "La resolución del expediente " + resolucion.folio() + " es de otra temporada: solo corrige "
                            + "partidos de su temporada.").con("resolucionId", resolucionId);
        }
        if (resolucion.sinSancion()) {
            throw ReglaNegocioException.prohibida("VAL-010",
                    "La resolución del expediente " + resolucion.folio() + " se dictó sin sanción: no ordena "
                            + "corregir un resultado.").con("resolucionId", resolucionId);
        }
        return resolucion;
    }

    private static void validarPeticion(CorregirResultadoRequest peticion) {
        if (peticion == null) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION, "Indica el resultado corregido.");
        }
        goles(peticion.golesLocal(), "golesLocal");
        goles(peticion.golesVisitante(), "golesVisitante");
        if ((peticion.penalesLocal() == null) != (peticion.penalesVisitante() == null)) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION,
                    "Registra los penales de los dos equipos o de ninguno.");
        }
        if (peticion.penalesLocal() != null) {
            goles(peticion.penalesLocal(), "penalesLocal");
            goles(peticion.penalesVisitante(), "penalesVisitante");
        }
        String motivo = peticion.motivo() == null ? "" : peticion.motivo().strip();
        if (motivo.length() < PartidosService.MINIMO_MOTIVO || motivo.length() > PartidosService.MAXIMO_MOTIVO) {
            throw ReglaNegocioException.invalida("RN-021", "Explica el motivo de la corrección con "
                    + PartidosService.MINIMO_MOTIVO + " a " + PartidosService.MAXIMO_MOTIVO
                    + " caracteres: queda en la versión del resultado.");
        }
        if (peticion.penalesLocal() != null && !peticion.golesLocal().equals(peticion.golesVisitante())) {
            throw ReglaNegocioException.noProcesable("RF-047",
                    "Los penales solo se registran cuando el marcador corregido es un empate.");
        }
    }

    private static void goles(Integer valor, String campo) {
        if (valor == null) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION, "Indica los goles de los dos equipos.")
                    .con("errores", List.of(errorDeCampo(campo, "Es obligatorio.")));
        }
        if (valor < 0 || valor > GOLES_MAXIMOS) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION,
                    "Los goles y los penales van de 0 a " + GOLES_MAXIMOS + ".")
                    .con("errores", List.of(errorDeCampo(campo, "Fuera de rango.")));
        }
    }

    private static Map<String, Object> errorDeCampo(String campo, String mensaje) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("campo", campo);
        error.put("mensaje", mensaje);
        return error;
    }

    private static boolean igualAlVigente(ResultadoDto vigente, CorregirResultadoRequest peticion, boolean porDefault) {
        return vigente.golesLocal() == peticion.golesLocal() && vigente.golesVisitante() == peticion.golesVisitante()
                && Objects.equals(vigente.penalesLocal(), peticion.penalesLocal())
                && Objects.equals(vigente.penalesVisitante(), peticion.penalesVisitante())
                && vigente.porDefault() == porDefault;
    }

    private List<ResultadoVersionDto> conFolios(List<ResultadoVersionDto> versiones) {
        Set<UUID> ids = versiones.stream()
                .filter(version -> version.resolucion() != null)
                .map(version -> version.resolucion().id())
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return versiones;
        }
        Map<UUID, String> folios = resoluciones.folios(ids);
        return versiones.stream()
                .map(version -> version.resolucion() == null ? version
                        : version.conFolio(folios.get(version.resolucion().id())))
                .toList();
    }

    private static Map<String, Object> detalleAuditoria(UUID partidoId, ResolucionDeCorreccion resolucion,
            ResultadoDto anterior, CorregirResultadoRequest peticion, boolean porDefault) {
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("partidoId", partidoId.toString());
        detalle.put("resolucionId", resolucion.id().toString());
        detalle.put("folio", resolucion.folio());
        detalle.put("versionAnterior", anterior.version());
        detalle.put("marcadorAnterior", marcador(anterior.golesLocal(), anterior.golesVisitante(),
                anterior.penalesLocal(), anterior.penalesVisitante()));
        detalle.put("marcadorNuevo", marcador(peticion.golesLocal(), peticion.golesVisitante(),
                peticion.penalesLocal(), peticion.penalesVisitante()));
        detalle.put("porDefaultAnterior", anterior.porDefault());
        detalle.put("porDefault", porDefault);
        return detalle;
    }

    private static String marcador(int local, int visitante, Integer penalesLocal, Integer penalesVisitante) {
        return local + "-" + visitante + (penalesLocal == null ? "" : " (" + penalesLocal + "-" + penalesVisitante + ")");
    }
}

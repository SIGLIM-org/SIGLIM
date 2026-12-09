package mx.tecnm.morelia.siglim.disciplina;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.FolioDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.Partes;
import mx.tecnm.morelia.siglim.disciplina.RecursosRepository.ExpedienteRecurrible;
import mx.tecnm.morelia.siglim.disciplina.RecursosRepository.FilaRecurso;
import mx.tecnm.morelia.siglim.disciplina.RecursosRepository.ParametroPlazo;
import mx.tecnm.morelia.siglim.disciplina.RecursosRepository.RecursoBloqueado;
import mx.tecnm.morelia.siglim.disciplina.RecursosRepository.ResolucionImpugnada;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recursos de inconformidad: el club interpone un recurso contra la resolución de primera instancia y el
 * Presidente lo resuelve como segunda instancia (RF-067, DEC-31, CU-013).
 *
 * <ul>
 *   <li><b>Permisos (ADR-0007).</b> Interponer con {@code disciplina.recurso:INTERPONER} en el ámbito del club
 *       que interpone, que debe ser parte del expediente; resolver con {@code disciplina.recurso:RESOLVER} sobre
 *       la liga. Un expediente fuera del ámbito responde {@code 404} como uno inexistente (VAL-024).</li>
 *   <li><b>Plazo (PEN-041).</b> Días hábiles desde la resolución impugnada, tomados de la versión vigente de
 *       los parámetros de la temporada ({@code plazoRecursoDiasHabiles}, 3 [DEMO] [PROPUESTA], «No oficial»
 *       mientras {@code esDemo}). Fuera de plazo responde {@code 409 RF-067}. Ver {@link PlazoRecurso}.</li>
 *   <li><b>Estados (ERS §4.3.4).</b> Interponer: expediente {@code RESUELTO → EN_RECURSO}, recurso
 *       {@code INTERPUESTO}; resolver: recurso {@code RESUELTO} y expediente {@code EN_RECURSO → CERRADO}. El
 *       servicio los valida antes ({@code 409 RF-067}) y el trigger {@code tg_recursos_expediente} los aplica y
 *       es la última garantía. Un recurso por resolución impugnada.</li>
 *   <li><b>Resolución de segunda instancia [PROPUESTA].</b> Es una resolución inmutable nueva en instancia
 *       {@code RECURSO} con los fundamentos del Presidente, que cita el mismo artículo y la misma marca «sin
 *       sanción» que la impugnada. No crea, modifica ni revoca sanciones: el ERS no define cómo (RN-006).</li>
 *   <li><b>Consultas (B-21.2, UI-017).</b> El listado de recursos usa el ámbito de
 *       {@code disciplina.expediente:CONSULTAR} y el plazo de un expediente las barreras de interponer.</li>
 *   <li><b>Auditoría (RF-093).</b> {@code INTERPONER_RECURSO} y {@code RESOLVER_RECURSO} (entidad
 *       {@code recursos}) con identificadores, folio y plazo; sin los argumentos del club ni los fundamentos,
 *       que pueden traer datos personales.</li>
 * </ul>
 *
 * <p>Refs: B-21.1, B-21.2, RF-067, UI-017, RF-065, RF-093, RN-021, VAL-015, VAL-024, PEN-041, DEC-31, DEC-71, ADR-0007
 */
@Service
public class RecursosService {

    static final String INTERPONER = "disciplina.recurso:INTERPONER";
    static final String RESOLVER = "disciplina.recurso:RESOLVER";
    static final String CONSULTAR = "disciplina.expediente:CONSULTAR";
    static final String MOTIVO_INTERPOSICION = "Recurso de inconformidad interpuesto por el club";
    static final String MOTIVO_RESOLUCION = "Recurso de inconformidad resuelto por el Presidente en segunda instancia";
    static final int MOTIVO_MINIMO = 10;
    static final int MOTIVO_MAXIMO = 2000;
    static final int FUNDAMENTOS_MAXIMOS = 4000;

    private static final String MODULO = "M-09";
    private static final String ENTIDAD = "recursos";
    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    private final RecursosRepository recursos;
    private final ExpedientesRepository expedientes;
    private final Autorizacion autorizacion;
    private final AuditoriaService auditoria;
    private final MotivoOperacion motivoOperacion;
    private final Clock reloj;
    private final UUID ligaId;

    RecursosService(RecursosRepository recursos, ExpedientesRepository expedientes, Autorizacion autorizacion,
            AuditoriaService auditoria, MotivoOperacion motivoOperacion, Clock reloj, SiglimPropiedades propiedades) {
        this.recursos = recursos;
        this.expedientes = expedientes;
        this.autorizacion = autorizacion;
        this.auditoria = auditoria;
        this.motivoOperacion = motivoOperacion;
        this.reloj = reloj;
        this.ligaId = propiedades.ligaId();
    }

    /**
     * Interpone un recurso contra la resolución de primera instancia del expediente (RF-067).
     *
     * <p>Orden: sin {@code INTERPONER} ({@code 403 VAL-015}) → motivo ({@code 400 VALIDACION}) → expediente
     * inexistente, fuera de ámbito o club que no es parte o no es de la sesión ({@code 404}) → varios clubes
     * posibles sin {@code clubId} ({@code 400 VALIDACION}) → expediente no {@code RESUELTO}
     * ({@code 409 RF-067}) → temporada sin parámetros ({@code 409 RF-100}) → fuera de plazo
     * ({@code 409 RF-067}).
     */
    @Transactional
    public RecursoDto interponer(UUID expedienteId, InterponerRecursoRequest peticion) {
        AlcanceAutorizacion alcance = autorizacion.alcance(INTERPONER);
        String motivo = recortar(peticion == null ? null : peticion.motivo());
        if (motivo == null || motivo.length() < MOTIVO_MINIMO || motivo.length() > MOTIVO_MAXIMO) {
            String mensaje = "Escribe los argumentos del recurso en " + MOTIVO_MINIMO + " a " + MOTIVO_MAXIMO
                    + " caracteres.";
            throw invalida(mensaje).con("errores", List.of(errorDeCampo("motivo", mensaje)));
        }
        ExpedienteRecurrible expediente = recursos.buscarExpediente(ligaId, expedienteId)
                .orElseThrow(() -> expedienteNoEncontrado(expedienteId));
        UUID clubId = clubQueInterpone(expedienteId, alcance, peticion.clubId());

        ResolucionImpugnada impugnada = impugnable(expediente);
        PlazoRecurso plazo = plazo(expediente.temporadaId(), impugnada);
        LocalDate hoy = hoy();
        if (plazo.vencidoEn(hoy)) {
            throw ReglaNegocioException.conflicto("RF-067", "El plazo para interponer el recurso venció el "
                            + plazo.fechaLimite() + " (" + plazo.diasHabiles() + " días hábiles desde la resolución).")
                    .con("fechaLimite", plazo.fechaLimite().toString())
                    .con("diasHabiles", plazo.diasHabiles());
        }

        motivoOperacion.fijar(MOTIVO_INTERPOSICION);
        UUID id = recursos.insertar(expedienteId, impugnada.id(), clubId, motivo, UsuarioActual.idRequerido());

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("folio", expediente.folio());
        detalle.put("expedienteId", expedienteId.toString());
        detalle.put("resolucionId", impugnada.id().toString());
        detalle.put("clubId", clubId.toString());
        detalle.put("plazoDiasHabiles", plazo.diasHabiles());
        detalle.put("fechaLimite", plazo.fechaLimite().toString());
        detalle.put("plazoNoOficial", plazo.noOficial());
        auditar("INTERPONER_RECURSO", id, MOTIVO_INTERPOSICION, detalle);
        return respuesta(id);
    }

    /**
     * Recursos del ámbito de la sesión, los más recientes primero (UI-017). Exige
     * {@code disciplina.expediente:CONSULTAR}: la liga ve todos; un club, los que interpuso; {@code PROPIO},
     * ninguno [PROPUESTA]. El mismo ámbito va en la página y en el total (ADR-0007).
     *
     * <p>Orden: sin el permiso ({@code 403 VAL-015}) → página o tamaño ({@code 400 VALIDACION}).
     */
    @Transactional(readOnly = true)
    public Pagina<RecursoDto> listar(EstadoRecurso estado, int pagina, int tamano) {
        AlcanceAutorizacion alcance = autorizacion.alcance(CONSULTAR);
        FiltroExpedientes.validarPagina(pagina, tamano);
        Map<UUID, ParametroPlazo> parametros = new HashMap<>();
        List<RecursoDto> contenido = recursos.listar(ligaId, alcance, estado, pagina, tamano).stream()
                .map(fila -> dto(fila, parametros.computeIfAbsent(fila.temporadaId(), this::parametro)))
                .toList();
        return Pagina.de(contenido, pagina, tamano, recursos.contar(ligaId, alcance, estado));
    }

    /**
     * Plazo para recurrir la resolución del expediente, con los días hábiles que le quedan y los clubes por los
     * que la sesión puede interponer (UI-017). Mismas barreras que {@link #interponer}, sin el plazo: un plazo
     * vencido se informa con {@code vencido = true}.
     *
     * <p>Orden: sin {@code INTERPONER} ({@code 403 VAL-015}) → expediente inexistente, fuera de ámbito o sin
     * club de la sesión entre sus partes ({@code 404}) → expediente no {@code RESUELTO} ({@code 409 RF-067}) →
     * temporada sin parámetros ({@code 409 RF-100}).
     */
    @Transactional(readOnly = true)
    public PlazoRecursoExpedienteDto plazoDe(UUID expedienteId) {
        AlcanceAutorizacion alcance = autorizacion.alcance(INTERPONER);
        ExpedienteRecurrible expediente = recursos.buscarExpediente(ligaId, expedienteId)
                .orElseThrow(() -> expedienteNoEncontrado(expedienteId));
        List<UUID> clubes = clubesPosibles(expedienteId, alcance);
        if (clubes.isEmpty()) {
            throw expedienteNoEncontrado(expedienteId);
        }
        ResolucionImpugnada impugnada = impugnable(expediente);
        PlazoRecurso plazo = plazo(expediente.temporadaId(), impugnada);
        LocalDate hoy = hoy();
        return new PlazoRecursoExpedienteDto(new FolioDto(expediente.id(), expediente.folio()), impugnada.id(), plazo,
                plazo.diasHabilesRestantesEn(hoy), plazo.vencidoEn(hoy), recursos.clubes(clubes));
    }

    /**
     * Resuelve el recurso en segunda instancia y cierra el expediente (RF-067, DEC-31).
     *
     * <p>Orden: sin {@code RESOLVER} ({@code 403 VAL-015}) → fundamentos ({@code 400 VALIDACION}) → recurso
     * inexistente o de otra liga ({@code 404}) → ya resuelto ({@code 409 RF-067}).
     */
    @Transactional
    public RecursoDto resolver(UUID id, ResolverRecursoRequest peticion) {
        autorizacion.exigir(RESOLVER, ObjetivoAutorizacion.deLiga());
        String fundamentos = recortar(peticion == null ? null : peticion.fundamentos());
        if (fundamentos == null || fundamentos.length() < MOTIVO_MINIMO || fundamentos.length() > FUNDAMENTOS_MAXIMOS) {
            String mensaje = "Escribe los fundamentos de la resolución del recurso en " + MOTIVO_MINIMO + " a "
                    + FUNDAMENTOS_MAXIMOS + " caracteres.";
            throw invalida(mensaje).con("errores", List.of(errorDeCampo("fundamentos", mensaje)));
        }
        RecursoBloqueado recurso = recursos.bloquear(ligaId, id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Recurso " + id));
        if (recurso.estado() != EstadoRecurso.INTERPUESTO) {
            throw ReglaNegocioException.conflicto("RF-067", "El recurso ya está resuelto; su resolución no se modifica.");
        }

        motivoOperacion.fijar(MOTIVO_RESOLUCION);
        UUID resolucionFinal = recursos.insertarResolucionDeRecurso(recurso.expedienteId(), recurso.articuloId(),
                fundamentos, recurso.sinSancion(), UsuarioActual.idRequerido());
        recursos.marcarResuelto(id, resolucionFinal);

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("folio", recurso.folio());
        detalle.put("expedienteId", recurso.expedienteId().toString());
        detalle.put("resolucionImpugnadaId", recurso.resolucionId().toString());
        detalle.put("resolucionFinalId", resolucionFinal.toString());
        detalle.put("clubId", recurso.clubId().toString());
        auditar("RESOLVER_RECURSO", id, MOTIVO_RESOLUCION, detalle);
        return respuesta(id);
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    /**
     * El club que interpone: uno de los clubes que son parte del expediente y que la sesión alcanza con
     * {@code INTERPONER}. Con {@code clubId} debe ser uno de ellos ({@code 404}); sin él, se usa el único
     * posible y, si hay varios, se pide ({@code 400}) [PROPUESTA].
     */
    private UUID clubQueInterpone(UUID expedienteId, AlcanceAutorizacion alcance, UUID solicitado) {
        List<UUID> posibles = clubesPosibles(expedienteId, alcance);
        if (solicitado != null) {
            if (!posibles.contains(solicitado)) {
                throw expedienteNoEncontrado(expedienteId);
            }
            return solicitado;
        }
        if (posibles.isEmpty()) {
            throw expedienteNoEncontrado(expedienteId);
        }
        if (posibles.size() > 1) {
            String mensaje = "Indica el club que interpone el recurso.";
            throw invalida(mensaje).con("errores", List.of(errorDeCampo("clubId", mensaje)));
        }
        return posibles.getFirst();
    }

    /** Clubes que son parte del expediente y que la sesión alcanza con {@code INTERPONER}. */
    private List<UUID> clubesPosibles(UUID expedienteId, AlcanceAutorizacion alcance) {
        Partes partes = expedientes.partes(expedienteId);
        return partes.clubes().stream()
                .filter(club -> alcance.todaLaLiga() || alcance.clubes().contains(club))
                .sorted()
                .toList();
    }

    /** La resolución que se impugnaría; {@code 409 RF-067} si el expediente no está {@code RESUELTO}. */
    private ResolucionImpugnada impugnable(ExpedienteRecurrible expediente) {
        if (expediente.estado() != EstadoExpediente.RESUELTO) {
            throw ReglaNegocioException.conflicto("RF-067", switch (expediente.estado()) {
                case ABIERTO, EN_REVISION -> "El expediente aún no tiene resolución; no admite recurso.";
                case EN_RECURSO -> "El expediente ya tiene un recurso en trámite.";
                case CERRADO -> "El expediente está cerrado; no admite recurso.";
                case RESUELTO -> throw new IllegalStateException();
            });
        }
        return recursos.resolucionImpugnable(expediente.id())
                .orElseThrow(() -> ReglaNegocioException.conflicto("RF-067",
                        "El expediente no tiene una resolución de primera instancia que impugnar."));
    }

    private LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ZONA_DE_NEGOCIO));
    }

    private PlazoRecurso plazo(UUID temporadaId, ResolucionImpugnada impugnada) {
        return plazo(temporadaId, impugnada.resueltaEn().atZoneSameInstant(ZONA_DE_NEGOCIO).toLocalDate());
    }

    private PlazoRecurso plazo(UUID temporadaId, LocalDate fechaResolucion) {
        ParametroPlazo parametro = parametro(temporadaId);
        return PlazoRecurso.desde(fechaResolucion, parametro.diasHabiles(), parametro.esDemo());
    }

    private ParametroPlazo parametro(UUID temporadaId) {
        return recursos.parametroPlazo(temporadaId)
                .orElseThrow(() -> ReglaNegocioException.conflicto("RF-100",
                        "La temporada no tiene parámetros registrados: no se conoce el plazo del recurso."));
    }

    private RecursoDto respuesta(UUID id) {
        FilaRecurso fila = recursos.buscar(ligaId, id).orElseThrow();
        return dto(fila, parametro(fila.temporadaId()));
    }

    private static RecursoDto dto(FilaRecurso fila, ParametroPlazo parametro) {
        PlazoRecurso plazo = PlazoRecurso.desde(
                fila.resolucionImpugnadaEn().atZoneSameInstant(ZONA_DE_NEGOCIO).toLocalDate(),
                parametro.diasHabiles(), parametro.esDemo());
        return new RecursoDto(fila.id(), fila.expediente(), fila.resolucionId(), fila.club(), fila.motivo(),
                fila.estado(), fila.interpuestoEn(), plazo, fila.resolucionFinalId());
    }

    private void auditar(String accion, UUID id, String motivo, Map<String, Object> detalle) {
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, accion, ENTIDAD, id.toString(), motivo, detalle));
    }

    private static RecursoNoEncontradoException expedienteNoEncontrado(UUID id) {
        return new RecursoNoEncontradoException("Expediente " + id);
    }

    private static ReglaNegocioException invalida(String mensaje) {
        return ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION, mensaje);
    }

    private static Map<String, Object> errorDeCampo(String campo, String mensaje) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("campo", campo);
        error.put("mensaje", mensaje);
        return error;
    }

    private static String recortar(String texto) {
        return texto == null || texto.isBlank() ? null : texto.strip();
    }
}

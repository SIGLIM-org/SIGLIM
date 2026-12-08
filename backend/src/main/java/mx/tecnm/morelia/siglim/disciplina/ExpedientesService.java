package mx.tecnm.morelia.siglim.disciplina;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.ExpedienteBloqueado;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.FilaExpediente;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.Involucrados;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.Partes;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.ResolucionDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.SancionBloqueada;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.SancionNueva;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.TemporadaFolio;
import mx.tecnm.morelia.siglim.disciplina.ResolverExpedienteRequest.SancionRequest;
import mx.tecnm.morelia.siglim.organizacion.EquipoService;
import mx.tecnm.morelia.siglim.partidos.EfectosResolucionService;
import mx.tecnm.morelia.siglim.partidos.EfectosResolucionService.EfectoRetroactivo;
import mx.tecnm.morelia.siglim.partidos.EfectosResolucionService.ResolucionAplicada;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import mx.tecnm.morelia.siglim.tesoreria.CobroMultaService;
import mx.tecnm.morelia.siglim.tesoreria.MultaSancionada;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Revisión y resolución de expedientes disciplinarios y consulta de sanciones (H-27.2, F-30, F-31).
 *
 * <ul>
 *   <li><b>Permisos (ADR-0007).</b> Consultar con {@code disciplina.expediente:CONSULTAR} en el ámbito del
 *       expediente (sus partes: involucrados y sujetos sancionados); abrir manualmente, revisar y resolver con
 *       {@code disciplina.expediente:RESOLVER} sobre la liga; publicar una sanción con
 *       {@code disciplina.sancion:PUBLICAR} sobre la liga (RF-068, DEC-288).</li>
 *   <li><b>Estados (ERS §4.3.4, RF-062).</b> {@code ABIERTO → EN_REVISION → RESUELTO}, validados aquí
 *       ({@code 409 RF-062}) y por {@code tg_expedientes_estado}; cada cambio lleva un motivo fijo que el
 *       trigger guarda en el historial (RN-021).</li>
 *   <li><b>Artículo (VAL-012, D-07).</b> Una resolución con sanción cita un artículo activo del catálogo de
 *       la liga; sin él responde {@code 422 VAL-012} y el expediente queda {@code EN_REVISION}. Nunca se
 *       inventan artículos.</li>
 *   <li><b>Sanción del catálogo (VAL-013).</b> Tipo y sujeto son los del artículo y el efecto se copia de
 *       él; los valores que el tipo no usa se rechazan. Lo que el catálogo no define no se automatiza.</li>
 *   <li><b>Vigencia (RF-063) [PROPUESTA].</b> Empieza en {@code vigenteDesde} o, por omisión, en la fecha de
 *       la resolución (zona de México). La suspensión es por partidos (los del artículo si no se envían) y
 *       no lleva fecha de fin; los demás tipos aceptan una fecha de fin opcional. La sanción nace
 *       {@code VIGENTE}: la suspensión o baja de un jugador bloquea su alineación (RF-064, RN-057, trigger
 *       {@code tg_alineaciones_validar}).</li>
 *   <li><b>Sujeto (RF-058) [PROPUESTA].</b> En un expediente por incidencia, el sujeto es un involucrado: la
 *       persona o el equipo, o el club de un equipo involucrado ({@code 422 RF-058}). En uno manual basta que
 *       exista en la liga ({@code 422 REFERENCIA_INVALIDA}).</li>
 *   <li><b>Inmutabilidad (RF-065).</b> No hay edición ni borrado: el expediente resuelto ya no admite otra
 *       resolución de primera instancia ({@code 409 RF-062}) y {@code tg_resoluciones_inmutable} rechaza
 *       cualquier {@code UPDATE} o {@code DELETE}.</li>
 *   <li><b>Efectos automáticos (B-22.1, DEC-302).</b> En la misma transacción: la sanción de baja de un
 *       equipo lo da de baja (RF-130) y, si el artículo {@code otorga_default_restantes}, otorga sus partidos
 *       pendientes por default al rival (RF-132); un artículo con efecto retroactivo hace perder a su equipo los
 *       partidos finalizados de la temporada en que jugó la persona sancionada, salvo los que ya había perdido
 *       (RF-131). Cada sanción {@code MULTA} genera su cobro {@code PENDIENTE} en Tesorería (B-23.1, RF-133). Si un
 *       efecto falla, nada se guarda. La pérdida de un partido concreto (H-28, corrección manual) sigue fuera.</li>
 *   <li><b>Auditoría (RF-093).</b> {@code ABRIR_EXPEDIENTE} (manual), {@code INICIAR_REVISION_EXPEDIENTE} y
 *       {@code RESOLVER_EXPEDIENTE}, sin fundamentos, descripciones ni datos personales; {@code PUBLICAR_SANCION}
 *       (entidad {@code sanciones}) con folio, tipo, sujeto y temporada, sin nombres, CURP ni monto.</li>
 * </ul>
 *
 * <p>Refs: H-27.2, B-20.1, B-22.1, B-23.1, RF-130, RF-133, RF-131, RF-132, RF-066, RF-068, RF-057, RF-058, RF-060, RF-062, RF-063, RF-064, RF-065, RF-093, RN-021, RN-057, VAL-012,
 * VAL-013, VAL-015, VAL-024, ADR-0007
 */
@Service
public class ExpedientesService {

    static final String CONSULTAR = "disciplina.expediente:CONSULTAR";
    static final String RESOLVER = "disciplina.expediente:RESOLVER";
    static final String PUBLICAR = "disciplina.sancion:PUBLICAR";
    static final String MOTIVO_PUBLICACION = "Difusión de la sanción autorizada por la Comisión Disciplinaria";
    static final String MOTIVO_MANUAL = "Expediente abierto manualmente por la Comisión Disciplinaria";
    static final String MOTIVO_REVISION = "Revisión iniciada por la Comisión Disciplinaria";
    static final String MOTIVO_RESOLUCION = "Expediente resuelto por la Comisión Disciplinaria";
    static final int MAXIMO_SANCIONES = 20;

    private static final String MODULO = "M-09";
    private static final String ENTIDAD = "expedientes";
    private static final String ENTIDAD_SANCION = "sanciones";
    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");
    private static final int DESCRIPCION_MINIMA = 10;
    private static final int DESCRIPCION_MAXIMA = 2000;
    private static final int FUNDAMENTOS_MAXIMOS = 4000;
    private static final int SMALLINT_MAXIMO = 32767;
    private static final BigDecimal MONTO_MAXIMO = new BigDecimal("9999999999.99");

    private final ExpedientesRepository expedientes;
    private final AperturaExpedientesRepository folios;
    private final ArticulosRepository articulos;
    private final Autorizacion autorizacion;
    private final AuditoriaService auditoria;
    private final MotivoOperacion motivoOperacion;
    private final Clock reloj;
    private final EquipoService equipos;
    private final EfectosResolucionService efectos;
    private final CobroMultaService cobrosDeMulta;
    private final UUID ligaId;

    ExpedientesService(ExpedientesRepository expedientes, AperturaExpedientesRepository folios,
            ArticulosRepository articulos, Autorizacion autorizacion, AuditoriaService auditoria,
            MotivoOperacion motivoOperacion, Clock reloj, EquipoService equipos, EfectosResolucionService efectos,
            CobroMultaService cobrosDeMulta, SiglimPropiedades propiedades) {
        this.expedientes = expedientes;
        this.cobrosDeMulta = cobrosDeMulta;
        this.equipos = equipos;
        this.efectos = efectos;
        this.folios = folios;
        this.articulos = articulos;
        this.autorizacion = autorizacion;
        this.auditoria = auditoria;
        this.motivoOperacion = motivoOperacion;
        this.reloj = reloj;
        this.ligaId = propiedades.ligaId();
    }

    // ── Consultas ───────────────────────────────────────────────────────────────────────────────

    /** Bandeja de expedientes del ámbito de la sesión (F-30, RF-057, RF-058). */
    @Transactional(readOnly = true)
    public Pagina<ExpedienteResumenDto> listar(FiltroExpedientes filtro) {
        AlcanceAutorizacion alcance = autorizacion.alcance(CONSULTAR);
        filtro.validar();
        return Pagina.de(expedientes.listar(ligaId, filtro, alcance), filtro.pagina(), filtro.tamano(),
                expedientes.contar(ligaId, filtro, alcance));
    }

    /**
     * Detalle del expediente con incidencia, involucrados, resoluciones y acciones (F-30, F-31). Orden: sin
     * {@code CONSULTAR} ({@code 403 VAL-015}) → inexistente o fuera de ámbito ({@code 404}, VAL-024).
     */
    @Transactional(readOnly = true)
    public ExpedienteDto consultar(UUID id) {
        autorizacion.alcance(CONSULTAR);
        FilaExpediente fila = expedientes.buscar(ligaId, id).orElseThrow(() -> noEncontrado(id));
        Partes partes = expedientes.partes(id);
        autorizacion.exigir(CONSULTAR, ObjetivoAutorizacion.deClubesYPersonas(partes.clubes(), partes.personas()));
        return detalle(fila);
    }

    /**
     * Sanciones del ámbito de la sesión, vigentes o no (RF-063, RF-064); con {@code vigente=true} es la lista
     * de castigados de todos los sujetos (RF-066, DEC-288). Cada sanción trae su contexto y sus acciones.
     */
    @Transactional(readOnly = true)
    public Pagina<SancionDto> listarSanciones(FiltroSanciones filtro) {
        AlcanceAutorizacion alcance = autorizacion.alcance(CONSULTAR);
        filtro.validar();
        boolean puedePublicar = puedePublicar();
        return Pagina.de(expedientes.listarSanciones(ligaId, filtro, alcance).stream()
                        .map(sancion -> conAcciones(sancion, puedePublicar)).toList(),
                filtro.pagina(), filtro.tamano(), expedientes.contarSanciones(ligaId, filtro, alcance));
    }

    /**
     * Autoriza la difusión de una sanción en el portal: publicar y autorizar son un solo paso
     * ({@code publicable} y {@code publicada_en}, RF-068, DEC-288). Una vez publicada no se retira
     * [PROPUESTA]. Orden: sin {@code PUBLICAR} ({@code 403 VAL-015}) → inexistente o de otra liga
     * ({@code 404}) → no {@code VIGENTE} ({@code 409 RF-068}) → ya publicada ({@code 409 RF-068}).
     */
    @Transactional
    public SancionDto publicarSancion(UUID id) {
        autorizacion.exigir(PUBLICAR, ObjetivoAutorizacion.deLiga());
        SancionBloqueada sancion = expedientes.bloquearSancion(ligaId, id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Sanción " + id));
        if (sancion.estado() != EstadoSancion.VIGENTE) {
            throw ReglaNegocioException.conflicto("RF-068", "Solo se publican sanciones vigentes.");
        }
        if (sancion.publicadaEn() != null) {
            throw ReglaNegocioException.conflicto("RF-068", "La sanción ya está publicada.");
        }
        expedientes.publicarSancion(id);
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("folio", sancion.folio());
        detalle.put("tipo", sancion.tipo().name());
        detalle.put("sujeto", sancion.sujeto().name());
        detalle.put("temporadaId", sancion.temporadaId().toString());
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, "PUBLICAR_SANCION", ENTIDAD_SANCION, id.toString(),
                MOTIVO_PUBLICACION, detalle));
        return conAcciones(expedientes.buscarSancion(ligaId, id).orElseThrow(), puedePublicar());
    }

    // ── Operaciones ─────────────────────────────────────────────────────────────────────────────

    /**
     * Abre un expediente manual {@code ABIERTO} (RF-057). Orden: sin {@code RESOLVER} ({@code 403 VAL-015}) →
     * temporada y descripción ({@code 400 VALIDACION}) → temporada de otra liga o inexistente
     * ({@code 422 REFERENCIA_INVALIDA}).
     */
    @Transactional
    public ExpedienteDto abrirManual(CrearExpedienteRequest peticion) {
        autorizacion.exigir(RESOLVER, ObjetivoAutorizacion.deLiga());
        List<Map<String, Object>> errores = new ArrayList<>();
        if (peticion == null || peticion.temporadaId() == null) {
            errores.add(errorDeCampo("temporadaId", "Indica la temporada."));
        }
        String descripcion = peticion == null ? null : recortar(peticion.descripcion());
        if (descripcion == null || descripcion.length() < DESCRIPCION_MINIMA
                || descripcion.length() > DESCRIPCION_MAXIMA) {
            errores.add(errorDeCampo("descripcion",
                    "Describe los hechos en " + DESCRIPCION_MINIMA + " a " + DESCRIPCION_MAXIMA + " caracteres."));
        }
        if (!errores.isEmpty()) {
            throw invalida("Revisa los datos del expediente.").con("errores", errores);
        }
        TemporadaFolio temporada = expedientes.buscarTemporada(ligaId, peticion.temporadaId())
                .orElseThrow(() -> ReglaNegocioException.noProcesable(ErroresTecnicos.REFERENCIA_INVALIDA,
                        "La temporada no existe en la liga."));
        UUID perfil = UsuarioActual.idRequerido();
        motivoOperacion.fijar(MOTIVO_MANUAL);
        String prefijo = AperturaExpedientes.PREFIJO_FOLIO + temporada.anio() + "-";
        String folio = prefijo + String.format("%04d", folios.siguienteConsecutivo(ligaId, prefijo));
        UUID id = expedientes.insertarManual(ligaId, temporada.id(), folio, descripcion, perfil);
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("folio", folio);
        detalle.put("origen", OrigenExpediente.MANUAL.name());
        detalle.put("temporadaId", temporada.id().toString());
        auditar("ABRIR_EXPEDIENTE", id, MOTIVO_MANUAL, detalle);
        return detalle(expedientes.buscar(ligaId, id).orElseThrow());
    }

    /**
     * Inicia la revisión: {@code ABIERTO → EN_REVISION} (RF-062). Orden: sin {@code RESOLVER}
     * ({@code 403 VAL-015}) → inexistente ({@code 404}) → no {@code ABIERTO} ({@code 409 RF-062}).
     */
    @Transactional
    public ExpedienteDto iniciarRevision(UUID id) {
        autorizacion.exigir(RESOLVER, ObjetivoAutorizacion.deLiga());
        ExpedienteBloqueado expediente = expedientes.bloquear(ligaId, id).orElseThrow(() -> noEncontrado(id));
        if (expediente.estado() != EstadoExpediente.ABIERTO) {
            throw ReglaNegocioException.conflicto("RF-062", "Solo se inicia la revisión de un expediente abierto; este "
                    + estadoLegible(expediente.estado()) + ".");
        }
        motivoOperacion.fijar(MOTIVO_REVISION);
        expedientes.cambiarEstado(id, EstadoExpediente.EN_REVISION);
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("folio", expediente.folio());
        auditar("INICIAR_REVISION_EXPEDIENTE", id, MOTIVO_REVISION, detalle);
        return detalle(expedientes.buscar(ligaId, id).orElseThrow());
    }

    /**
     * Resuelve el expediente con un artículo, fundamentos y sanciones: {@code EN_REVISION → RESUELTO} con una
     * resolución inmutable y sanciones {@code VIGENTE} (RF-062, RF-063, RF-065). Todo en una transacción.
     *
     * <p>Orden: sin {@code RESOLVER} ({@code 403 VAL-015}) → forma de la petición ({@code 400 VALIDACION}
     * con {@code errores}) → inexistente ({@code 404}) → no {@code EN_REVISION} ({@code 409 RF-062}) → sin
     * artículo ({@code 422 VAL-012}) → artículo inexistente o inactivo ({@code 422 REFERENCIA_INVALIDA}) →
     * sin sanciones ({@code 422 RF-062}) → sanción que el artículo no define ({@code 422 VAL-013}) → sujeto
     * ajeno a la incidencia ({@code 422 RF-058}) o inexistente ({@code 422 REFERENCIA_INVALIDA}) → vigencia
     * ({@code 422 RF-063}).
     */
    @Transactional
    public ExpedienteDto resolver(UUID id, ResolverExpedienteRequest peticion) {
        autorizacion.exigir(RESOLVER, ObjetivoAutorizacion.deLiga());
        Peticion valida = validarForma(peticion);
        ExpedienteBloqueado expediente = expedientes.bloquear(ligaId, id).orElseThrow(() -> noEncontrado(id));
        if (expediente.estado() != EstadoExpediente.EN_REVISION) {
            throw ReglaNegocioException.conflicto("RF-062", expediente.estado() == EstadoExpediente.ABIERTO
                    ? "Inicia la revisión del expediente antes de resolverlo."
                    : "El expediente ya " + estadoLegible(expediente.estado())
                            + "; su resolución no se modifica.");
        }
        ArticuloDto articulo = null;
        if (!valida.sinSancion() && valida.articuloId() == null) {
            throw ReglaNegocioException.noProcesable("VAL-012",
                    "Sin un artículo identificado el expediente sigue en revisión. Elige el artículo del reglamento.");
        }
        if (valida.articuloId() != null) {
            articulo = articulos.buscar(ligaId, valida.articuloId()).filter(ArticuloDto::activo)
                    .orElseThrow(() -> ReglaNegocioException.noProcesable(ErroresTecnicos.REFERENCIA_INVALIDA,
                            "El artículo no existe en el catálogo de la liga o está inactivo."));
        }
        if (!valida.sinSancion() && valida.sanciones().isEmpty()) {
            throw ReglaNegocioException.noProcesable("RF-062",
                    "Indica al menos una sanción o resuelve el expediente sin sanción.");
        }
        LocalDate hoy = LocalDate.now(reloj.withZone(ZONA_DE_NEGOCIO));
        List<SancionNueva> sanciones = valida.sinSancion() ? List.of()
                : sancionesDelArticulo(expediente, Objects.requireNonNull(articulo), valida.sanciones(), hoy);

        UUID perfil = UsuarioActual.idRequerido();
        motivoOperacion.fijar(MOTIVO_RESOLUCION);
        UUID resolucionId = expedientes.insertarResolucion(id, valida.articuloId(), valida.fundamentos(),
                valida.sinSancion(), perfil);
        List<Map<String, Object>> auditadas = new ArrayList<>();
        List<UUID> sancionIds = new ArrayList<>();
        for (SancionNueva sancion : sanciones) {
            UUID sancionId = expedientes.insertarSancion(resolucionId, expediente.temporadaId(), sancion);
            sancionIds.add(sancionId);
            auditadas.add(sancionAuditada(sancionId, sancion));
        }
        expedientes.cambiarEstado(id, EstadoExpediente.RESUELTO);
        Map<String, Object> efectosAplicados = articulo == null ? Map.of()
                : aplicarEfectos(new ResolucionAplicada(resolucionId, expediente.folio(), expediente.temporadaId()),
                        articulo, sanciones, sancionIds);

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("folio", expediente.folio());
        detalle.put("resolucionId", resolucionId.toString());
        detalle.put("articuloId", articulo == null ? null : articulo.id().toString());
        detalle.put("articuloNumero", articulo == null ? null : articulo.numero());
        detalle.put("sinSancion", valida.sinSancion());
        detalle.put("sanciones", auditadas);
        detalle.put("efectos", efectosAplicados);
        auditar("RESOLVER_EXPEDIENTE", id, MOTIVO_RESOLUCION, detalle);
        return detalle(expedientes.buscar(ligaId, id).orElseThrow());
    }

    // ── Efectos automáticos (B-22.1) ────────────────────────────────────────────────────────────

    /**
     * Aplica en la misma transacción los efectos que el artículo indica (RF-130 a RF-132, DEC-31, DEC-32,
     * DEC-302): la baja del equipo sancionado con baja y, si el artículo {@code otorga_default_restantes}, sus
     * partidos pendientes por default al rival; y, si el efecto del artículo es retroactivo, la pérdida de los
     * partidos en que jugó la persona sancionada; y el cobro {@code PENDIENTE} de cada multa (RF-133). La baja de un club y el efecto retroactivo sobre un equipo o un
     * club no se automatizan: el catálogo no los define. Cada efecto lo audita su módulo.
     *
     * @return resumen para la auditoría de la resolución: solo identificadores
     */
    private Map<String, Object> aplicarEfectos(ResolucionAplicada resolucion, ArticuloDto articulo,
            List<SancionNueva> sanciones, List<UUID> sancionIds) {
        List<String> bajas = new ArrayList<>();
        List<String> cobros = new ArrayList<>();
        List<String> otorgados = new ArrayList<>();
        List<String> perdidos = new ArrayList<>();
        List<String> conservados = new ArrayList<>();
        for (int i = 0; i < sanciones.size(); i++) {
            SancionNueva sancion = sanciones.get(i);
            if (sancion.tipo() == TipoSancion.MULTA) {
                cobros.add(cobrosDeMulta.generar(new MultaSancionada(ligaId, resolucion.temporadaId(),
                        sancionIds.get(i), resolucion.folio(), articulo.numero(), sancion.personaId(),
                        sancion.equipoId(), sancion.clubId(), sancion.monto())).toString());
            }
            if (sancion.tipo() == TipoSancion.BAJA && sancion.sujeto() == SujetoSancion.EQUIPO) {
                if (equipos.darDeBajaPorResolucion(sancion.equipoId(), resolucion.resolucionId(), resolucion.folio())) {
                    bajas.add(sancion.equipoId().toString());
                }
                if (articulo.otorgaDefaultRestantes()) {
                    efectos.otorgarRestantes(resolucion, sancion.equipoId()).forEach(p -> otorgados.add(p.toString()));
                }
            }
            if (sancion.efecto() == EfectoSancion.RETROACTIVO && sancion.sujeto() == SujetoSancion.JUGADOR) {
                EfectoRetroactivo efecto = efectos.aplicarRetroactiva(resolucion, sancion.personaId());
                efecto.perdidos().forEach(p -> perdidos.add(p.toString()));
                efecto.conservados().forEach(p -> conservados.add(p.toString()));
            }
        }
        if (!bajas.isEmpty() || !otorgados.isEmpty() || !perdidos.isEmpty()) {
            // Cada efecto fijó su propio motivo; vuelve el de la resolución para lo que se escriba después.
            motivoOperacion.fijar(MOTIVO_RESOLUCION);
        }
        Map<String, Object> resumen = new LinkedHashMap<>();
        resumen.put("equiposDadosDeBaja", bajas);
        resumen.put("partidosOtorgadosPorDefault", otorgados);
        resumen.put("partidosPerdidosRetroactivos", perdidos);
        resumen.put("partidosYaPerdidos", conservados);
        resumen.put("cobrosDeMulta", cobros);
        return resumen;
    }

    // ── Reglas de la resolución ─────────────────────────────────────────────────────────────────

    /** {@code 400 VALIDACION} con {@code errores} por campo; no consulta la base. */
    private static Peticion validarForma(ResolverExpedienteRequest peticion) {
        if (peticion == null) {
            throw invalida("Envía la resolución.");
        }
        List<Map<String, Object>> errores = new ArrayList<>();
        String fundamentos = recortar(peticion.fundamentos());
        if (fundamentos == null || fundamentos.length() < DESCRIPCION_MINIMA
                || fundamentos.length() > FUNDAMENTOS_MAXIMOS) {
            errores.add(errorDeCampo("fundamentos",
                    "Escribe los fundamentos en " + DESCRIPCION_MINIMA + " a " + FUNDAMENTOS_MAXIMOS + " caracteres."));
        }
        boolean sinSancion = Boolean.TRUE.equals(peticion.sinSancion());
        List<SancionRequest> sanciones = peticion.sanciones() == null ? List.of() : peticion.sanciones();
        if (sinSancion && !sanciones.isEmpty()) {
            errores.add(errorDeCampo("sanciones", "Una resolución sin sanción no lleva sanciones."));
        }
        if (sanciones.size() > MAXIMO_SANCIONES) {
            errores.add(errorDeCampo("sanciones", "Hasta " + MAXIMO_SANCIONES + " sanciones por resolución."));
        }
        for (int i = 0; i < sanciones.size(); i++) {
            validarSancion("sanciones[" + i + "]", sanciones.get(i), errores);
        }
        if (!errores.isEmpty()) {
            throw invalida("Revisa los datos de la resolución.").con("errores", errores);
        }
        return new Peticion(peticion.articuloId(), fundamentos, sinSancion, sanciones);
    }

    private static void validarSancion(String campo, SancionRequest sancion, List<Map<String, Object>> errores) {
        if (sancion == null) {
            errores.add(errorDeCampo(campo, "La sanción está vacía."));
            return;
        }
        long sujetos = Stream.of(sancion.personaId(), sancion.equipoId(), sancion.clubId())
                .filter(Objects::nonNull).count();
        if (sujetos != 1) {
            errores.add(errorDeCampo(campo, "Indica a quién se sanciona: una persona, un equipo o un club."));
        }
        if (sancion.partidos() != null && (sancion.partidos() < 1 || sancion.partidos() > SMALLINT_MAXIMO)) {
            errores.add(errorDeCampo(campo + ".partidos", "Van de 1 a " + SMALLINT_MAXIMO + "."));
        }
        if (sancion.puntos() != null && (sancion.puntos() < 1 || sancion.puntos() > SMALLINT_MAXIMO)) {
            errores.add(errorDeCampo(campo + ".puntos", "Van de 1 a " + SMALLINT_MAXIMO + "."));
        }
        if (sancion.monto() != null && (sancion.monto().signum() <= 0 || sancion.monto().compareTo(MONTO_MAXIMO) > 0
                || sancion.monto().scale() > 2)) {
            errores.add(errorDeCampo(campo + ".monto", "Va de 0.01 a " + MONTO_MAXIMO + " con dos decimales."));
        }
        if (sancion.vigenteDesde() != null && sancion.vigenteHasta() != null
                && sancion.vigenteHasta().isBefore(sancion.vigenteDesde())) {
            errores.add(errorDeCampo(campo + ".vigenteHasta", "No puede ser anterior al inicio de la vigencia."));
        }
    }

    /** Aplica el catálogo (VAL-013), el sujeto (RF-058) y la vigencia (RF-063) a cada sanción. */
    private List<SancionNueva> sancionesDelArticulo(ExpedienteBloqueado expediente, ArticuloDto articulo,
            List<SancionRequest> peticiones, LocalDate hoy) {
        Involucrados involucrados = expediente.incidenciaId() == null ? null
                : expedientes.involucradosDeIncidencia(expediente.incidenciaId());
        List<SancionNueva> sanciones = new ArrayList<>();
        for (int i = 0; i < peticiones.size(); i++) {
            SancionRequest sancion = peticiones.get(i);
            String campo = "sanciones[" + i + "]";
            if ((sancion.tipo() != null && sancion.tipo() != articulo.tipoSancion())
                    || (sancion.sujeto() != null && sancion.sujeto() != articulo.sujeto())) {
                throw sinCatalogo(campo, "El artículo " + articulo.numero() + " define "
                        + legible(articulo.tipoSancion()) + " a " + legible(articulo.sujeto())
                        + "; esa sanción no está en el catálogo.");
            }
            UUID sujetoId = switch (articulo.sujeto()) {
                case JUGADOR -> sancion.personaId();
                case EQUIPO -> sancion.equipoId();
                case CLUB -> sancion.clubId();
            };
            if (sujetoId == null) {
                throw sinCatalogo(campo, "El artículo " + articulo.numero() + " sanciona a "
                        + legible(articulo.sujeto()) + ".");
            }
            validarSujeto(campo, articulo.sujeto(), sujetoId, involucrados);
            Integer partidos = valor(campo, "partidos", sancion.partidos(), articulo.partidosSuspension(),
                    articulo.tipoSancion() == TipoSancion.SUSPENSION_PARTIDOS);
            Integer puntos = valor(campo, "puntos", sancion.puntos(), articulo.puntos(),
                    articulo.tipoSancion() == TipoSancion.PERDIDA_PUNTOS);
            BigDecimal monto = valor(campo, "monto", sancion.monto(), articulo.montoMulta(),
                    articulo.tipoSancion() == TipoSancion.MULTA);
            LocalDate desde = sancion.vigenteDesde() == null ? hoy : sancion.vigenteDesde();
            if (sancion.vigenteHasta() != null) {
                if (articulo.tipoSancion() == TipoSancion.SUSPENSION_PARTIDOS) {
                    throw ReglaNegocioException.noProcesable("RF-063", "La suspensión termina al cumplir sus "
                            + "partidos; no lleva fecha de fin.").con("errores",
                            List.of(errorDeCampo(campo + ".vigenteHasta", "No aplica a la suspensión por partidos.")));
                }
                if (sancion.vigenteHasta().isBefore(desde)) {
                    throw ReglaNegocioException.noProcesable("RF-063", "La vigencia no puede terminar antes de "
                            + "empezar.").con("errores",
                            List.of(errorDeCampo(campo + ".vigenteHasta", "Es anterior al inicio de la vigencia.")));
                }
            }
            sanciones.add(new SancionNueva(articulo.tipoSancion(), articulo.sujeto(), articulo.efecto(),
                    articulo.sujeto() == SujetoSancion.JUGADOR ? sujetoId : null,
                    articulo.sujeto() == SujetoSancion.EQUIPO ? sujetoId : null,
                    articulo.sujeto() == SujetoSancion.CLUB ? sujetoId : null,
                    partidos, puntos, monto, desde, sancion.vigenteHasta()));
        }
        return sanciones;
    }

    /** El valor enviado o el del artículo si el tipo lo usa; {@code 422 VAL-013} si el tipo no lo usa. */
    private static <T> T valor(String campo, String nombre, T enviado, T delArticulo, boolean aplica) {
        if (!aplica) {
            if (enviado != null) {
                throw sinCatalogo(campo + "." + nombre, "Ese valor no aplica al tipo de sanción del artículo.");
            }
            return null;
        }
        T valor = enviado != null ? enviado : delArticulo;
        if (valor == null) {
            throw sinCatalogo(campo + "." + nombre, "El artículo no fija este valor; indícalo en la sanción.");
        }
        return valor;
    }

    private void validarSujeto(String campo, SujetoSancion sujeto, UUID sujetoId, Involucrados involucrados) {
        if (involucrados != null) {
            boolean involucrado = switch (sujeto) {
                case JUGADOR -> involucrados.personas().contains(sujetoId);
                case EQUIPO -> involucrados.equipos().contains(sujetoId);
                case CLUB -> involucrados.clubesDeEquipos().contains(sujetoId);
            };
            if (!involucrado) {
                throw ReglaNegocioException.noProcesable("RF-058",
                        "Solo se sanciona a quien está involucrado en la incidencia del expediente.")
                        .con("errores", List.of(errorDeCampo(campo, "No es un involucrado de la incidencia.")));
            }
            return;
        }
        boolean existe = switch (sujeto) {
            case JUGADOR -> expedientes.existePersona(sujetoId);
            case EQUIPO -> expedientes.existeEquipo(ligaId, sujetoId);
            case CLUB -> expedientes.existeClub(ligaId, sujetoId);
        };
        if (!existe) {
            throw ReglaNegocioException.noProcesable(ErroresTecnicos.REFERENCIA_INVALIDA,
                    "A quien se sanciona no existe en la liga.")
                    .con("errores", List.of(errorDeCampo(campo, "No existe.")));
        }
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private ExpedienteDto detalle(FilaExpediente fila) {
        List<AccionExpediente> acciones = new ArrayList<>();
        if ((fila.estado() == EstadoExpediente.ABIERTO || fila.estado() == EstadoExpediente.EN_REVISION)
                && autorizacion.permite(RESOLVER, ObjetivoAutorizacion.deLiga())) {
            acciones.add(fila.estado() == EstadoExpediente.ABIERTO
                    ? AccionExpediente.INICIAR_REVISION : AccionExpediente.RESOLVER);
        }
        boolean puedePublicar = puedePublicar();
        List<ResolucionDto> resoluciones = expedientes.resoluciones(fila.id()).stream()
                .map(r -> new ResolucionDto(r.id(), r.instancia(), r.articulo(), r.fundamentos(), r.sinSancion(),
                        r.resueltaEn(), r.sanciones().stream().map(s -> conAcciones(s, puedePublicar)).toList()))
                .toList();
        return new ExpedienteDto(fila.id(), fila.folio(), fila.origen(), fila.estado(), fila.descripcion(),
                fila.abiertoEn(), fila.temporada(), fila.incidencia(), fila.partido(),
                expedientes.involucradosDe(List.of(fila.id())).getOrDefault(fila.id(), List.of()),
                resoluciones, List.copyOf(acciones));
    }

    private boolean puedePublicar() {
        return autorizacion.permite(PUBLICAR, ObjetivoAutorizacion.deLiga());
    }

    /** {@link AccionSancion#PUBLICAR} solo para una sanción {@code VIGENTE} sin publicar y con el permiso. */
    private static SancionDto conAcciones(SancionDto sancion, boolean puedePublicar) {
        boolean publicable = puedePublicar && sancion.estado() == EstadoSancion.VIGENTE && sancion.publicadaEn() == null;
        return sancion.conAcciones(publicable ? List.of(AccionSancion.PUBLICAR) : List.of());
    }

    private static Map<String, Object> sancionAuditada(UUID id, SancionNueva sancion) {
        Map<String, Object> auditada = new LinkedHashMap<>();
        auditada.put("id", id.toString());
        auditada.put("tipo", sancion.tipo().name());
        auditada.put("sujeto", sancion.sujeto().name());
        auditada.put("partidos", sancion.partidos());
        auditada.put("puntos", sancion.puntos());
        auditada.put("monto", sancion.monto() == null ? null : sancion.monto().toPlainString());
        auditada.put("vigenteDesde", sancion.vigenteDesde().toString());
        auditada.put("vigenteHasta", sancion.vigenteHasta() == null ? null : sancion.vigenteHasta().toString());
        return auditada;
    }

    private void auditar(String accion, UUID id, String motivo, Map<String, Object> detalle) {
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, accion, ENTIDAD, id.toString(), motivo, detalle));
    }

    private static ReglaNegocioException sinCatalogo(String campo, String mensaje) {
        return ReglaNegocioException.noProcesable("VAL-013", mensaje)
                .con("errores", List.of(errorDeCampo(campo, mensaje)));
    }

    private static RecursoNoEncontradoException noEncontrado(UUID id) {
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

    private static String estadoLegible(EstadoExpediente estado) {
        return switch (estado) {
            case ABIERTO -> "está abierto";
            case EN_REVISION -> "está en revisión";
            case RESUELTO -> "está resuelto";
            case EN_RECURSO -> "está en recurso";
            case CERRADO -> "está cerrado";
        };
    }

    private static String legible(TipoSancion tipo) {
        return switch (tipo) {
            case SUSPENSION_PARTIDOS -> "suspensión por partidos";
            case MULTA -> "multa";
            case PERDIDA_PUNTOS -> "pérdida de puntos";
            case PERDIDA_PARTIDO -> "pérdida del partido";
            case BAJA -> "baja";
        };
    }

    private static String legible(SujetoSancion sujeto) {
        return switch (sujeto) {
            case JUGADOR -> "un jugador";
            case EQUIPO -> "un equipo";
            case CLUB -> "un club";
        };
    }

    /** Petición con la forma ya validada. */
    private record Peticion(UUID articuloId, String fundamentos, boolean sinSancion, List<SancionRequest> sanciones) {
    }
}

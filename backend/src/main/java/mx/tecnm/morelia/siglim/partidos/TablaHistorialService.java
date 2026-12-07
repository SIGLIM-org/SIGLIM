package mx.tecnm.morelia.siglim.partidos;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.TablaHistorialRepository.EstadoCierre;
import mx.tecnm.morelia.siglim.partidos.TablaHistorialRepository.JornadaEnLiga;
import mx.tecnm.morelia.siglim.partidos.TablaHistorialRepository.Registro;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaAprobada;
import mx.tecnm.morelia.siglim.partidos.eventos.PartidoFinalizadoPorResolucion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Foto de la tabla de posiciones al cerrar cada jornada (B-16.1, RF-051).
 *
 * <ul>
 *   <li><b>Cuándo se guarda.</b> Oyente síncrono de {@link CedulaAprobada}, en la misma transacción
 *       de la aprobación (ADR-0006), como los expedientes de M-09, y al cancelar un partido en
 *       {@link PartidosService#transicionar}, porque el último pendiente puede cerrar la jornada
 *       (DEC-274). La jornada cierra cuando todos
 *       sus partidos están {@code FINALIZADO} o {@code CANCELADO} y al menos uno se finalizó
 *       <b>[PROPUESTA]</b>: una jornada sin partidos jugados no cambia la tabla y no genera foto.
 *       Solo las jornadas de la fase regular tienen foto: la liguilla no cambia la tabla (DEC-300).
 *       Si guardar la foto falla, la aprobación se revierte (RNF-004).</li>
 *   <li><b>Una sola foto.</b> Bloquea la jornada ({@code FOR UPDATE}) y usa
 *       {@code UNIQUE (jornada_id)} con {@code ON CONFLICT ... DO NOTHING}: dos últimas
 *       aprobaciones simultáneas se procesan una después de la otra y solo una escribe y audita.
 *       La foto no se reemplaza cuando después se corrige un resultado (RF-052): es el estado de la
 *       tabla al cierre (RF-051).</li>
 *   <li><b>Consulta.</b> {@code GET /jornadas/{id}/tabla} exige
 *       {@code partidos.partido:CONSULTAR} con el mismo ámbito que la tabla vigente (ADR-0007); una
 *       jornada de otra liga o fuera de ámbito responde {@code 404} (VAL-024). Si la jornada todavía
 *       no cerró, {@code 409 RF-051} explica que aún no hay foto. {@code GET
 *       /grupos/{id}/tabla/historial} lista las jornadas del grupo que ya tienen foto, para que F-29
 *       permita elegir la jornada (B-16.2). La tabla vigente se sigue calculando en cada consulta
 *       (RN-022).</li>
 *   <li><b>Auditoría (RF-093).</b> {@code GUARDAR_TABLA_HISTORIAL} en M-08 sobre
 *       {@code tabla_historial} ({@code entidad_id} = jornada) con grupo, número de jornada, filas,
 *       versión de parámetros y conteo de partidos; sin datos personales.</li>
 * </ul>
 *
 * <p>Refs: B-16.1, B-16.2, B-25.2, B-22.1, RF-051, RF-052, RF-093, RNF-004, RN-022, VAL-024, DEC-274, DEC-300, ADR-0006,
 * ADR-0007
 */
@Service
public class TablaHistorialService {

    static final String CONSULTAR = TablaPosicionesService.CONSULTAR;
    static final String ACCION_AUDITORIA = "GUARDAR_TABLA_HISTORIAL";
    static final String MOTIVO_CIERRE = "Tabla guardada automáticamente al cerrar la jornada";
    private static final String MODULO = "M-08";
    private static final String ENTIDAD = "tabla_historial";

    private final TablaHistorialRepository historial;
    private final TablaPosicionesService tablas;
    private final Autorizacion autorizacion;
    private final AuditoriaService auditoria;
    private final JsonMapper json;
    private final UUID ligaId;

    TablaHistorialService(TablaHistorialRepository historial, TablaPosicionesService tablas,
            Autorizacion autorizacion, AuditoriaService auditoria, JsonMapper json, SiglimPropiedades propiedades) {
        this.historial = historial;
        this.tablas = tablas;
        this.autorizacion = autorizacion;
        this.auditoria = auditoria;
        this.json = json;
        this.ligaId = propiedades.ligaId();
    }

    /**
     * Guarda la foto de la tabla si la aprobación cerró la jornada del partido. Lo llama el
     * publicador de {@link CedulaAprobada} dentro de la transacción de la aprobación.
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void alAprobarCedula(CedulaAprobada evento) {
        guardarSiCerro(evento.ligaId(), evento.partidoId());
    }

    /**
     * Guarda la foto si el partido que una resolución finalizó por default cerró la jornada (B-22.1, RF-132):
     * es el último pendiente igual que con una cédula o una cancelación.
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void alFinalizarPorResolucion(PartidoFinalizadoPorResolucion evento) {
        guardarSiCerro(evento.ligaId(), evento.partidoId());
    }

    /**
     * Guarda la foto si la jornada del partido acaba de cerrar. La llaman la aprobación de la cédula
     * ({@link #alAprobarCedula}) y la cancelación del partido ({@link PartidosService#transicionar}): si el
     * último partido pendiente de la jornada se cancela, la jornada también cierra (DEC-274).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void guardarSiCerro(UUID ligaPartido, UUID partidoId) {
        JornadaEnLiga jornada = historial.bloquearJornadaDePartido(ligaPartido, partidoId).orElse(null);
        if (jornada == null || historial.existe(jornada.id())) {
            return;
        }
        EstadoCierre cierre = historial.estadoCierre(jornada.id())
                .orElseThrow(() -> new IllegalStateException("La jornada " + jornada.id() + " bloqueada no existe"));
        if (!cierre.cerrada()) {
            return;
        }
        TablaPosicionesDto tabla = tablas.tablaParaHistorial(jornada.grupoId());
        Optional<OffsetDateTime> generadaEn = historial.insertar(jornada.grupoId(), jornada.id(),
                json.writeValueAsString(tabla));
        if (generadaEn.isEmpty()) {
            return;
        }
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("grupoId", jornada.grupoId().toString());
        detalle.put("jornadaNumero", jornada.numero());
        detalle.put("filas", tabla.filas().size());
        detalle.put("versionParametros", tabla.parametros() == null ? null : tabla.parametros().version());
        detalle.put("partidos", cierre.partidos());
        detalle.put("finalizados", cierre.finalizados());
        detalle.put("cancelados", cierre.partidos() - cierre.finalizados() - cierre.pendientes());
        auditoria.registrar(new EventoAuditoria(ligaPartido, MODULO, ACCION_AUDITORIA, ENTIDAD,
                jornada.id().toString(), MOTIVO_CIERRE, detalle));
    }

    /**
     * Jornadas del grupo que ya tienen foto, por número (B-16.2). Mismo permiso y ámbito que la
     * tabla vigente: {@code 403 VAL-015} sin permiso y {@code 404} si el grupo no existe, es de otra
     * liga o queda fuera de ámbito (VAL-024).
     */
    @Transactional(readOnly = true)
    public List<TablaHistorialResumenDto> listar(UUID grupoId) {
        AlcanceAutorizacion alcance = autorizacion.alcance(CONSULTAR);
        if (!tablas.grupoVisible(grupoId, alcance)) {
            throw new RecursoNoEncontradoException("Grupo " + grupoId);
        }
        return historial.listar(grupoId).stream()
                .map(foto -> new TablaHistorialResumenDto(
                        new TablaHistorialDto.JornadaDto(foto.jornadaId(), foto.numero()), foto.generadaEn()))
                .toList();
    }

    /**
     * Foto de la jornada. {@code 403 VAL-015} sin permiso, {@code 404} si la jornada es de otra liga
     * o su grupo queda fuera del ámbito, y {@code 409 RF-051} si todavía no cerró.
     */
    @Transactional(readOnly = true)
    public TablaHistorialDto consultar(UUID jornadaId) {
        AlcanceAutorizacion alcance = autorizacion.alcance(CONSULTAR);
        JornadaEnLiga jornada = historial.buscarJornada(ligaId, jornadaId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Jornada " + jornadaId));
        if (!tablas.grupoVisible(jornada.grupoId(), alcance)) {
            throw new RecursoNoEncontradoException("Jornada " + jornadaId);
        }
        Registro registro = historial.buscar(jornadaId)
                .orElseThrow(() -> ReglaNegocioException.conflicto("RF-051", "La jornada " + jornada.numero()
                        + " todavía no ha cerrado: la tabla se guarda cuando todos sus partidos están finalizados o "
                        + "cancelados y al menos uno se finalizó."));
        return new TablaHistorialDto(new TablaHistorialDto.JornadaDto(jornada.id(), jornada.numero()),
                registro.generadaEn(), json.readValue(registro.datos(), TablaPosicionesDto.class));
    }
}

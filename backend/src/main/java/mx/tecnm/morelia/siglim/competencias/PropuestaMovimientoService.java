package mx.tecnm.morelia.siglim.competencias;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.competencias.CalculoMovimientos.CategoriaMovimiento;
import mx.tecnm.morelia.siglim.competencias.CalculoMovimientos.EquipoEnTabla;
import mx.tecnm.morelia.siglim.competencias.CalculoMovimientos.Restricciones;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.TemporadaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.FaseRegular;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.CategoriaOmitidaDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.MovimientoDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoRepository.CategoriaTemporada;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoRepository.PropuestaGuardada;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoRepository.Reglas;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesService;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Propuesta de ascensos y descensos de una temporada: generarla con la tabla final y las reglas
 * configurables, y validarla u observarla (M-10.1, B-24.1).
 *
 * <ul>
 *   <li><b>Generación (RF-069 a RF-073, RF-075, DEC-312, DEC-313).</b>
 *       {@code POST /temporadas/{id}/propuestas-movimiento} con {@code competencias.propuesta:GENERAR} sobre
 *       la liga (Programador [PROPUESTA]). Con la temporada bloqueada valida, en orden: sin propuesta
 *       pendiente ni validada ({@code 409 RF-073}), temporada fuera de configuración ({@code 409 RF-070}),
 *       parámetros vigentes ({@code 409 RF-100}), reglas que mueven equipos y alguna categoría con superior
 *       o inferior configurada ({@code 409 RF-069}). Por cada categoría que mueve equipos revisa: una sola
 *       categoría inferior ({@code RF-069}), un solo grupo y fase regular terminada ({@code RF-070}) y tabla
 *       final sin empates pendientes ({@code VAL-011}); la que no cumple se omite con su causa en
 *       {@code categoriasOmitidas} y no frena a las demás (DEC-316). Si se omiten todas responde
 *       {@code 409 RF-070} con {@code categoriasOmitidas}. Luego calcula con {@link CalculoMovimientos},
 *       guarda la propuesta {@code PROPUESTA} con la versión de parámetros usada, su detalle y las
 *       omitidas, y audita {@code GENERAR_PROPUESTA_MOVIMIENTO}. Las reglas viajan con {@code esDemo} para rotularlas
 *       «No oficial» (DEC-65, DEC-72).</li>
 *   <li><b>Resolución (RF-074, RN-035, DEC-314).</b> {@code POST /propuestas-movimiento/{id}/resolucion}
 *       con {@code competencias.propuesta:APROBAR} sobre la liga (Presidente). Orden: permiso → propuesta
 *       de la liga ({@code 404}) → sigue {@code PROPUESTA} ({@code 409 RF-074}) → decisión presente
 *       ({@code 400 VALIDACION}) → quien la generó no la resuelve ({@code 403 RF-074}) → motivo de 10 a
 *       500 caracteres ({@code 400 RN-021}). Guarda quién, cuándo y el motivo, y audita
 *       {@code VALIDAR_PROPUESTA_MOVIMIENTO} u {@code OBSERVAR_PROPUESTA_MOVIMIENTO} con el motivo.
 *       Una propuesta observada permite generar otra; la validada es definitiva.</li>
 *   <li><b>Consulta (DEC-315).</b> {@code GET /temporadas/{id}/propuestas-movimiento} y
 *       {@code GET /propuestas-movimiento/{id}} con cualquiera de los dos permisos sobre la liga.</li>
 * </ul>
 *
 * <p>Validar no mueve equipos: los aplica la configuración de la temporada siguiente.
 *
 * <p>Refs: B-24.1, RF-069 a RF-075, RF-093, RF-100, VAL-011, VAL-015, RN-021, RN-034, RN-035, RN-052,
 * DEC-29, DEC-312 a DEC-316, ADR-0006, ADR-0007
 */
@Service
public class PropuestaMovimientoService {

    static final String GENERAR = "competencias.propuesta:GENERAR";
    static final String APROBAR = "competencias.propuesta:APROBAR";
    private static final String MODULO = "M-10";
    private static final String ENTIDAD = "propuestas_movimiento";
    /** [PROPUESTA] Igual que las demás operaciones con motivo del sistema (RN-021). */
    static final int MINIMO_MOTIVO = 10;
    static final int MAXIMO_MOTIVO = 500;

    private final PropuestaMovimientoRepository propuestas;
    private final LiguillaRepository liguillas;
    private final TablaPosicionesService tablas;
    private final Autorizacion autorizacion;
    private final AuditoriaService auditoria;
    private final UUID ligaId;

    PropuestaMovimientoService(PropuestaMovimientoRepository propuestas, LiguillaRepository liguillas,
            TablaPosicionesService tablas, Autorizacion autorizacion, AuditoriaService auditoria,
            SiglimPropiedades propiedades) {
        this.propuestas = propuestas;
        this.liguillas = liguillas;
        this.tablas = tablas;
        this.autorizacion = autorizacion;
        this.auditoria = auditoria;
        this.ligaId = propiedades.ligaId();
    }

    /** Propuestas de la temporada, de la más reciente a la más antigua, con su detalle. */
    @Transactional(readOnly = true)
    public List<PropuestaMovimientoDto> listar(UUID temporadaId) {
        exigirConsulta();
        propuestas.buscarTemporada(ligaId, temporadaId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Temporada " + temporadaId));
        return propuestas.propuestasDeTemporada(temporadaId).stream().map(this::aDto).toList();
    }

    /** Una propuesta de la liga con su detalle. */
    @Transactional(readOnly = true)
    public PropuestaMovimientoDto consultar(UUID propuestaId) {
        exigirConsulta();
        return aDto(propuestas.buscarPropuesta(ligaId, propuestaId).orElseThrow(() -> noExiste(propuestaId)));
    }

    /**
     * Calcula los ascensos y descensos con la tabla final y guarda la propuesta (RF-073).
     *
     * @return la propuesta guardada, igual que {@link #consultar(UUID)}
     */
    @Transactional
    public PropuestaMovimientoDto generar(UUID temporadaId) {
        autorizacion.exigir(GENERAR, ObjetivoAutorizacion.deLiga());
        TemporadaDto temporada = propuestas.bloquearTemporada(ligaId, temporadaId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Temporada " + temporadaId));
        propuestas.estadoVigente(temporadaId).ifPresent(estado -> {
            throw ReglaNegocioException.conflicto("RF-073", estado == EstadoPropuestaMovimiento.VALIDADA
                    ? "La temporada ya tiene una propuesta de ascensos y descensos validada."
                    : "La temporada ya tiene una propuesta de ascensos y descensos pendiente de validar.");
        });
        if (temporada.estado() == EstadoTemporada.CONFIGURACION) {
            throw ReglaNegocioException.conflicto("RF-070", "La temporada está en configuración: los ascensos y "
                    + "descensos se proponen al terminar la fase regular.");
        }
        Reglas reglas = propuestas.reglasVigentes(temporadaId).orElseThrow(() -> ReglaNegocioException.conflicto(
                "RF-100", "La temporada no tiene parámetros: define cuántos equipos suben y bajan antes de "
                        + "proponer los ascensos y descensos."));
        int ascienden = reglas.dto().equiposAscienden();
        int descienden = reglas.dto().equiposDescienden();
        List<CategoriaTemporada> conMovimientos = propuestas.categorias(ligaId, temporadaId).stream()
                .filter(c -> (c.superior() != null && ascienden > 0) || (c.inferiores() > 0 && descienden > 0))
                .toList();
        if (conMovimientos.isEmpty()) {
            throw ReglaNegocioException.conflicto("RF-069", ascienden == 0 && descienden == 0
                    ? "Los parámetros vigentes no suben ni bajan equipos (0 y 0)."
                    : "Ninguna categoría de la temporada tiene configurada una categoría superior o inferior.");
        }

        List<CategoriaLista> listas = new ArrayList<>();
        List<CategoriaOmitidaDto> omitidas = new ArrayList<>();
        for (CategoriaTemporada categoria : conMovimientos) {
            Evaluacion evaluacion = evaluar(categoria, descienden);
            if (evaluacion.omitida() == null) {
                listas.add(evaluacion.lista());
            } else {
                omitidas.add(evaluacion.omitida());
            }
        }
        if (listas.isEmpty()) {
            throw ReglaNegocioException.conflicto("RF-070", "Ninguna categoría se pudo calcular: revisa la causa "
                    + "de cada una en categoriasOmitidas.").con("categoriasOmitidas", omitidas);
        }
        Map<UUID, Restricciones> restricciones = propuestas.restricciones(temporadaId);
        List<MovimientoDto> movimientos = new ArrayList<>();
        for (CategoriaLista lista : listas) {
            movimientos.addAll(CalculoMovimientos.calcular(lista.categoria(), lista.tabla(), restricciones,
                    ascienden, descienden));
        }

        UUID perfil = UsuarioActual.idRequerido();
        UUID propuestaId = propuestas.insertarPropuesta(temporadaId, reglas.id(), perfil, omitidas);
        movimientos.forEach(movimiento -> propuestas.insertarMovimiento(propuestaId, movimiento));

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("temporadaId", temporadaId.toString());
        detalle.put("versionParametros", reglas.dto().version());
        detalle.put("esDemo", reglas.dto().esDemo());
        detalle.put("ascensos", contar(movimientos, TipoMovimiento.ASCENSO, false));
        detalle.put("descensos", contar(movimientos, TipoMovimiento.DESCENSO, false));
        detalle.put("excluidos", contar(movimientos, TipoMovimiento.ASCENSO, true));
        detalle.put("categoriasOmitidas", omitidas.size());
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, "GENERAR_PROPUESTA_MOVIMIENTO", ENTIDAD,
                propuestaId.toString(), null, detalle));
        return consultarGuardada(propuestaId);
    }

    /**
     * Valida u observa una propuesta pendiente (RF-074, DEC-314).
     *
     * @param peticion la decisión y su motivo
     */
    @Transactional
    public PropuestaMovimientoDto resolver(UUID propuestaId, ResolverPropuestaMovimientoRequest peticion) {
        autorizacion.exigir(APROBAR, ObjetivoAutorizacion.deLiga());
        PropuestaGuardada propuesta = propuestas.bloquearPropuesta(ligaId, propuestaId)
                .orElseThrow(() -> noExiste(propuestaId));
        if (propuesta.estado() != EstadoPropuestaMovimiento.PROPUESTA) {
            throw ReglaNegocioException.conflicto("RF-074", "La propuesta ya está "
                    + propuesta.estado().name().toLowerCase() + ": solo una propuesta pendiente se valida u observa.");
        }
        DecisionPropuestaMovimiento decision = peticion == null ? null : peticion.decision();
        if (decision == null) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION, "Indica si la propuesta se valida o se observa.");
        }
        UUID perfil = UsuarioActual.idRequerido();
        if (perfil.equals(propuesta.generadaPor().id())) {
            throw ReglaNegocioException.prohibida("RF-074", "Quien generó la propuesta no puede validarla ni "
                    + "observarla: la resuelve otro usuario con el permiso.");
        }
        String motivo = motivoValido(peticion.motivo());

        if (propuestas.resolver(propuestaId, decision.estado(), perfil, motivo) == 0) {
            throw ReglaNegocioException.conflicto("RF-074",
                    "La propuesta cambió de estado mientras se procesaba; vuelve a consultarla.");
        }
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("temporadaId", propuesta.temporada().id().toString());
        detalle.put("estadoAnterior", EstadoPropuestaMovimiento.PROPUESTA.name());
        detalle.put("estado", decision.estado().name());
        String accion = decision == DecisionPropuestaMovimiento.VALIDADA
                ? "VALIDAR_PROPUESTA_MOVIMIENTO" : "OBSERVAR_PROPUESTA_MOVIMIENTO";
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, accion, ENTIDAD, propuestaId.toString(), motivo,
                detalle));
        return consultarGuardada(propuestaId);
    }

    /**
     * Revisa, en el orden del {@code POST}, si una categoría que mueve equipos se puede calcular: da su
     * tabla final o la causa por la que se omite (DEC-316). La superior viene ya filtrada a una categoría
     * activa; la inferior solo cuenta si hay descensos.
     */
    private Evaluacion evaluar(CategoriaTemporada categoria, int descienden) {
        String nombre = categoria.categoria().nombre();
        if (descienden > 0 && categoria.inferiores() > 1) {
            return omitida(categoria, "RF-069", "Varias categorías tienen a " + nombre + " como superior: deja "
                    + "solo una para saber a cuál descienden sus equipos.");
        }
        if (categoria.grupos() != 1) {
            // [PENDIENTE] Cómo se combinan las tablas de varios grupos de una categoría: no lo dice DEC-29.
            return omitida(categoria, "RF-070", categoria.grupos() == 0
                    ? nombre + " no tiene grupos en la temporada."
                    : nombre + " tiene " + categoria.grupos() + " grupos: la propuesta solo se calcula para "
                            + "categorías de un grupo mientras la Liga define cómo se combinan sus tablas.");
        }
        FaseRegular regular = liguillas.faseRegular(categoria.grupoId());
        if (regular.total() == 0 || regular.pendientes() > 0) {
            String falta = regular.total() == 0 ? "no tiene partidos de la fase regular"
                    : regular.pendientes() == 1 ? "tiene 1 partido de la fase regular sin resultado oficial"
                    : "tiene " + regular.pendientes() + " partidos de la fase regular sin resultado oficial";
            return omitida(categoria, "RF-070", nombre + " " + falta + ": la propuesta se genera con la tabla "
                    + "final.");
        }
        TablaPosicionesDto tabla = tablas.tablaDelGrupo(categoria.grupoId());
        if (!tabla.empatesPendientes().isEmpty()) {
            return omitida(categoria, "VAL-011", nombre + " tiene equipos empatados en la tabla final: registra "
                    + "el sorteo del empate y genera otra propuesta.");
        }
        List<EquipoEnTabla> filas = tabla.filas().stream()
                .map(fila -> new EquipoEnTabla(new ReferenciaDto(fila.equipo().id(), fila.equipo().nombre()),
                        fila.posicion()))
                .toList();
        ReferenciaDto inferior = descienden > 0 ? categoria.inferior() : null;
        return new Evaluacion(new CategoriaLista(new CategoriaMovimiento(categoria.categoria(),
                categoria.superior(), inferior), filas), null);
    }

    private static Evaluacion omitida(CategoriaTemporada categoria, String codigo, String motivo) {
        return new Evaluacion(null, new CategoriaOmitidaDto(categoria.categoria(), codigo, motivo));
    }

    /** Sin ninguno de los dos permisos, responde como si faltara el de aprobar ({@code 403 VAL-015}). */
    private void exigirConsulta() {
        if (!autorizacion.permite(GENERAR, ObjetivoAutorizacion.deLiga())) {
            autorizacion.exigir(APROBAR, ObjetivoAutorizacion.deLiga());
        }
    }

    private PropuestaMovimientoDto consultarGuardada(UUID propuestaId) {
        return aDto(propuestas.buscarPropuesta(ligaId, propuestaId).orElseThrow(() -> noExiste(propuestaId)));
    }

    private PropuestaMovimientoDto aDto(PropuestaGuardada propuesta) {
        return new PropuestaMovimientoDto(propuesta.id(), propuesta.temporada(), propuesta.estado(),
                propuestas.reglas(propuesta.parametrosId()).dto(), propuesta.generadaPor(), propuesta.generadaEn(),
                propuesta.validadaPor(), propuesta.validadaEn(), propuesta.observaciones(),
                propuestas.movimientos(propuesta.id()), propuesta.categoriasOmitidas());
    }

    private static int contar(List<MovimientoDto> movimientos, TipoMovimiento tipo, boolean excluido) {
        return (int) movimientos.stream().filter(m -> m.tipo() == tipo && m.excluido() == excluido).count();
    }

    private static String motivoValido(String motivo) {
        String texto = motivo == null ? "" : motivo.strip();
        if (texto.length() < MINIMO_MOTIVO || texto.length() > MAXIMO_MOTIVO) {
            throw ReglaNegocioException.invalida("RN-021", "Escribe un motivo de " + MINIMO_MOTIVO + " a "
                    + MAXIMO_MOTIVO + " caracteres para validar u observar la propuesta.");
        }
        return texto;
    }

    private static RecursoNoEncontradoException noExiste(UUID propuestaId) {
        return new RecursoNoEncontradoException("Propuesta de movimiento " + propuestaId);
    }

    /** Categoría lista para calcular: sus adyacentes y su tabla final. */
    private record CategoriaLista(CategoriaMovimiento categoria, List<EquipoEnTabla> tabla) {
    }

    /** Resultado de revisar una categoría: lista para calcular u omitida con su causa (DEC-316). */
    private record Evaluacion(CategoriaLista lista, CategoriaOmitidaDto omitida) {
    }
}

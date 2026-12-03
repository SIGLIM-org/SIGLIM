package mx.tecnm.morelia.siglim.competencias;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.BloqueoDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ClasificadoDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.EquipoLlaveDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.FaseDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.LlaveDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.PartidoLlaveDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.FaseGuardada;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.FaseRegular;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.GrupoLiguilla;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.ParametrosLiguilla;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.EmpatePendienteDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.FilaTablaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesService;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Liguilla de un grupo: consultar y generar la clasificación con todas sus llaves (M-10, B-25.1).
 *
 * <ul>
 *   <li><b>Consulta (DEC-295).</b> {@code GET /grupos/{id}/liguilla} con {@code partidos.partido:CONSULTAR}
 *       y el ámbito de la tabla de posiciones (lo aplica {@link TablaPosicionesService#consultar(UUID)};
 *       fuera de ámbito, {@code 404}). Con fase, devuelve lo guardado. Sin fase, una vista previa con la
 *       tabla vigente y {@code bloqueos}: todas las condiciones de DEC-292 que faltan, con el mismo
 *       código con que respondería el {@code POST}.</li>
 *   <li><b>Generación (DEC-291, RF-076 a RF-078).</b> {@code POST /grupos/{id}/liguilla} con
 *       {@code competencias.fase:EDITAR} sobre la liga (Programador). Con el grupo bloqueado valida, en
 *       orden: no existe ya ({@code 409 RF-076}), temporada {@code ACTIVA} ({@code 409 RF-077}),
 *       parámetros vigentes ({@code 409 RF-100}), formato soportado ({@code 409 RF-076}, DEC-294), fase
 *       regular terminada ({@code 409 RF-077} con {@code pendientes}), al menos N equipos
 *       ({@code 409 RF-077}) y sin empate en las posiciones 1 a N ({@code 409 VAL-011} con
 *       {@code empatesPendientes}). Luego crea en una transacción la fase {@code EN_JUEGO} con la versión
 *       vigente de parámetros, la clasificación en {@code clasificados_fase} y todas las llaves, y audita
 *       {@code GENERAR_LIGUILLA}. No se regenera ni se borra.</li>
 *   <li><b>Clasificación y siembra (DEC-293).</b> Los N primeros de {@code calcular_tabla()} con la versión
 *       vigente de parámetros y los sorteos registrados; la siembra es la posición y nunca decide el
 *       nombre. La llave es fija con el orden clásico ({@link Siembra}); el equipo A es el mejor sembrado
 *       y juega de local.</li>
 * </ul>
 *
 * <p><b>Partidos, avance y campeón (B-25.2, DEC-299).</b> Con fase, cada llave trae su partido no
 * cancelado con el resultado oficial vigente (una sola consulta para todas, sin N+1) y {@code programable}
 * (dos equipos, sin partido activo y sin ganador); la fase trae campeón y subcampeón. Aquí solo se leen: el
 * partido se liga a la llave en {@code programacion} (DEC-296) y el avance lo escribe
 * {@link AvanceLiguillaService} (DEC-297, DEC-298).
 *
 * <p>Refs: B-25.1, B-25.2, RF-076, RF-077, RF-078, RF-080, RF-081, RF-093, RF-100, VAL-011, RN-022, DEC-28,
 * DEC-291 a DEC-296, DEC-299, ADR-0006, ADR-0007
 */
@Service
public class LiguillaService {

    static final String EDITAR = "competencias.fase:EDITAR";
    private static final String MODULO = "M-10";
    private static final String ACCION_AUDITORIA = "GENERAR_LIGUILLA";
    /** Único formato que se genera por ahora (DEC-294). */
    static final String PARTIDO_UNICO = "PARTIDO_UNICO";

    private final LiguillaRepository liguillas;
    private final TablaPosicionesService tablas;
    private final Autorizacion autorizacion;
    private final AuditoriaService auditoria;
    private final UUID ligaId;

    LiguillaService(LiguillaRepository liguillas, TablaPosicionesService tablas, Autorizacion autorizacion,
            AuditoriaService auditoria, SiglimPropiedades propiedades) {
        this.liguillas = liguillas;
        this.tablas = tablas;
        this.autorizacion = autorizacion;
        this.auditoria = auditoria;
        this.ligaId = propiedades.ligaId();
    }

    /** La liguilla guardada o, sin ella, la vista previa y lo que impide generarla (DEC-295). */
    @Transactional(readOnly = true)
    public LiguillaDto consultar(UUID grupoId) {
        TablaPosicionesDto tabla = tablas.consultar(grupoId);
        GrupoLiguilla grupo = liguillas.buscarGrupo(ligaId, grupoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Grupo " + grupoId));
        Optional<FaseGuardada> fase = liguillas.fase(grupoId);
        if (fase.isPresent()) {
            return guardada(grupo, fase.get());
        }
        ParametrosLiguilla parametros = liguillas.parametrosVigentes(grupo.temporada().id()).orElse(null);
        List<Bloqueo> bloqueos = evaluar(grupo, parametros, tabla);
        return vistaPrevia(grupo, parametros, tabla, bloqueos);
    }

    /**
     * Clasifica a los N primeros de la tabla y crea la fase con todas sus llaves (DEC-291).
     *
     * @return la liguilla guardada, igual que {@link #consultar(UUID)}
     */
    @Transactional
    public LiguillaDto generar(UUID grupoId) {
        autorizacion.exigir(EDITAR, ObjetivoAutorizacion.deLiga());
        GrupoLiguilla grupo = liguillas.bloquearGrupo(ligaId, grupoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Grupo " + grupoId));
        if (liguillas.fase(grupoId).isPresent()) {
            throw ReglaNegocioException.conflicto("RF-076", "La liguilla de este grupo ya se generó y no se vuelve "
                    + "a generar. Consulta sus llaves.");
        }
        ParametrosLiguilla parametros = liguillas.parametrosVigentes(grupo.temporada().id()).orElse(null);
        TablaPosicionesDto tabla = tablas.tablaDelGrupo(grupoId);
        List<Bloqueo> bloqueos = evaluar(grupo, parametros, tabla);
        if (!bloqueos.isEmpty()) {
            throw bloqueos.getFirst().excepcion();
        }

        int n = parametros.clasificados();
        List<FilaTablaDto> clasificados = tabla.filas().subList(0, n);
        UUID perfil = UsuarioActual.idRequerido();
        UUID faseId = liguillas.insertarFase(grupoId, parametros.id(), perfil);
        Map<Integer, UUID> equipoPorSiembra = new HashMap<>();
        for (FilaTablaDto fila : clasificados) {
            liguillas.insertarClasificado(faseId, fila.equipo().id(), fila.posicion(), fila.posicion(), fila.puntos());
            equipoPorSiembra.put(fila.posicion(), fila.equipo().id());
        }
        insertarLlaves(faseId, n, equipoPorSiembra);

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("grupoId", grupoId.toString());
        detalle.put("versionParametros", parametros.version());
        detalle.put("clasificados", clasificados.stream().map(fila -> fila.equipo().id().toString()).toList());
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, ACCION_AUDITORIA, "fases", faseId.toString(), null,
                detalle));
        return guardada(grupo, liguillas.fase(grupoId).orElseThrow());
    }

    /**
     * Inserta las llaves de la final hacia la ronda 1 para enlazar cada una con la llave a la que avanza
     * su ganador; los equipos solo van en la ronda 1.
     */
    private void insertarLlaves(UUID faseId, int n, Map<Integer, UUID> equipoPorSiembra) {
        int rondas = Siembra.rondas(n);
        List<Siembra.Par> pares = Siembra.paresRondaUno(n);
        Map<Integer, UUID> rondaSiguiente = Map.of();
        for (int ronda = rondas; ronda >= 1; ronda--) {
            Map<Integer, UUID> rondaActual = new HashMap<>();
            for (int orden = 1; orden <= Siembra.llavesEnRonda(n, ronda); orden++) {
                UUID equipoA = null;
                UUID equipoB = null;
                if (ronda == 1) {
                    Siembra.Par par = pares.get(orden - 1);
                    equipoA = equipoPorSiembra.get(par.siembraA());
                    equipoB = equipoPorSiembra.get(par.siembraB());
                }
                UUID siguiente = ronda == rondas ? null : rondaSiguiente.get(Siembra.ordenSiguiente(orden));
                rondaActual.put(orden, liguillas.insertarLlave(faseId, ronda, orden, equipoA, equipoB, siguiente));
            }
            rondaSiguiente = rondaActual;
        }
    }

    /**
     * Todas las condiciones de DEC-292 que no se cumplen, en el orden en que las valida el {@code POST}.
     * Sin parámetros no se conoce N, así que no se evalúan los equipos ni los empates.
     */
    private List<Bloqueo> evaluar(GrupoLiguilla grupo, ParametrosLiguilla parametros, TablaPosicionesDto tabla) {
        List<Bloqueo> bloqueos = new ArrayList<>();
        EstadoTemporada estado = grupo.temporada().estado();
        if (estado != EstadoTemporada.ACTIVA) {
            bloqueos.add(new Bloqueo("RF-077", "La temporada está en " + estado.texto() + ": la liguilla solo se "
                    + "genera con la temporada activa.", Map.of()));
        }
        if (parametros == null) {
            bloqueos.add(new Bloqueo("RF-100", "La temporada no tiene parámetros: defínelos, con los clasificados y el "
                    + "formato de la liguilla, antes de generarla.", Map.of()));
        } else if (!PARTIDO_UNICO.equals(parametros.formato()) || !parametros.empatePorPenales()) {
            bloqueos.add(new Bloqueo("RF-076", "Por ahora la liguilla solo se genera a partido único con penales; "
                    + "cambia los parámetros de la temporada.", Map.of()));
        }
        FaseRegular regular = liguillas.faseRegular(grupo.grupo().id());
        if (regular.total() == 0) {
            bloqueos.add(new Bloqueo("RF-077", "El grupo no tiene partidos de la fase regular: la liguilla se genera "
                    + "cuando la fase regular termina.", Map.of("pendientes", 0)));
        } else if (regular.pendientes() > 0) {
            String partidos = regular.pendientes() == 1 ? "Falta 1 partido" : "Faltan " + regular.pendientes()
                    + " partidos";
            bloqueos.add(new Bloqueo("RF-077", partidos + " de la fase regular por jugarse o por tener resultado "
                    + "oficial: la liguilla se genera cuando la fase regular termina.",
                    Map.of("pendientes", regular.pendientes())));
        }
        if (parametros != null) {
            int n = parametros.clasificados();
            if (tabla.filas().size() < n) {
                bloqueos.add(new Bloqueo("RF-077", "El grupo tiene " + tabla.filas().size() + " equipos en la tabla y "
                        + "la liguilla necesita " + n + " clasificados; ajusta los clasificados en los parámetros de "
                        + "la temporada.", Map.of()));
            } else {
                List<EmpatePendienteDto> empates = empatesEnElCorte(tabla, n);
                if (!empates.isEmpty()) {
                    bloqueos.add(new Bloqueo("VAL-011", "Hay equipos empatados en lugares que clasifican a la "
                            + "liguilla. Registra el sorteo del empate en la tabla de posiciones antes de generarla.",
                            Map.of("empatesPendientes", empates)));
                }
            }
        }
        return bloqueos;
    }

    /**
     * Posiciones de 1 a N que comparten dos o más equipos: la siembra es la posición, así que cualquiera
     * de ellas cambia las llaves. Con la fase regular terminada son los empates pendientes de la tabla.
     */
    private static List<EmpatePendienteDto> empatesEnElCorte(TablaPosicionesDto tabla, int n) {
        Map<Integer, List<FilaTablaDto>> porPosicion = new LinkedHashMap<>();
        tabla.filas().stream()
                .filter(fila -> fila.posicion() <= n)
                .forEach(fila -> porPosicion.computeIfAbsent(fila.posicion(), p -> new ArrayList<>()).add(fila));
        return porPosicion.entrySet().stream()
                .filter(entrada -> entrada.getValue().size() > 1)
                .map(entrada -> new EmpatePendienteDto(entrada.getKey(),
                        entrada.getValue().stream().map(FilaTablaDto::equipo).toList()))
                .toList();
    }

    /** Vista previa: clasificados y ronda 1 con la tabla vigente, si hay N equipos sin empates en el corte. */
    private static LiguillaDto vistaPrevia(GrupoLiguilla grupo, ParametrosLiguilla parametros, TablaPosicionesDto tabla,
            List<Bloqueo> bloqueos) {
        List<ClasificadoDto> clasificados = List.of();
        List<LlaveDto> llaves = List.of();
        int rondas = 0;
        if (parametros != null) {
            int n = parametros.clasificados();
            rondas = Siembra.rondas(n);
            if (tabla.filas().size() >= n && empatesEnElCorte(tabla, n).isEmpty()) {
                clasificados = tabla.filas().subList(0, n).stream()
                        .map(fila -> new ClasificadoDto(fila.posicion(), fila.posicion(),
                                new ReferenciaDto(fila.equipo().id(), fila.equipo().nombre()), fila.puntos()))
                        .toList();
                Map<Integer, ClasificadoDto> porSiembra = porSiembra(clasificados);
                llaves = Siembra.paresRondaUno(n).stream()
                        .map(par -> new LlaveDto(null, 1, par.orden(), equipo(porSiembra.get(par.siembraA())),
                                equipo(porSiembra.get(par.siembraB())), null, null, null, false))
                        .toList();
            }
        }
        return new LiguillaDto(grupo.grupo(), grupo.temporada(), grupo.categoria(),
                parametros == null ? null : parametros.dto(), null, clasificados, rondas, llaves,
                bloqueos.stream().map(Bloqueo::dto).toList());
    }

    /** Lo guardado: la fase con la versión de parámetros que usó, su clasificación y sus llaves. */
    private LiguillaDto guardada(GrupoLiguilla grupo, FaseGuardada fase) {
        ParametrosLiguilla parametros = liguillas.parametros(fase.parametrosId());
        List<ClasificadoDto> clasificados = liguillas.clasificados(fase.id());
        Map<UUID, Integer> siembraPorEquipo = new HashMap<>();
        clasificados.forEach(c -> siembraPorEquipo.put(c.equipo().id(), c.siembra()));
        Map<UUID, PartidoLlaveDto> partidos = liguillas.partidosDeLlaves(fase.id());
        List<LlaveDto> llaves = liguillas.llaves(fase.id()).stream()
                .map(llave -> {
                    PartidoLlaveDto partido = partidos.get(llave.id());
                    boolean programable = llave.equipoA() != null && llave.equipoB() != null && partido == null
                            && llave.ganador() == null;
                    return new LlaveDto(llave.id(), llave.ronda(), llave.orden(),
                            equipo(llave.equipoA(), siembraPorEquipo), equipo(llave.equipoB(), siembraPorEquipo),
                            llave.ganador(), llave.siguienteLlaveId(), partido, programable);
                })
                .toList();
        FaseDto faseDto = new FaseDto(fase.id(), fase.estado(), parametros.version(), fase.configuradaPor(),
                fase.creadaEn(), fase.campeon(), fase.subcampeon());
        return new LiguillaDto(grupo.grupo(), grupo.temporada(), grupo.categoria(), parametros.dto(), faseDto,
                clasificados, Siembra.rondas(parametros.clasificados()), llaves, List.of());
    }

    private static Map<Integer, ClasificadoDto> porSiembra(List<ClasificadoDto> clasificados) {
        Map<Integer, ClasificadoDto> mapa = new HashMap<>();
        clasificados.forEach(c -> mapa.put(c.siembra(), c));
        return mapa;
    }

    private static EquipoLlaveDto equipo(ClasificadoDto clasificado) {
        return new EquipoLlaveDto(clasificado.equipo().id(), clasificado.equipo().nombre(), clasificado.siembra());
    }

    private static EquipoLlaveDto equipo(ReferenciaDto equipo, Map<UUID, Integer> siembraPorEquipo) {
        return equipo == null ? null : new EquipoLlaveDto(equipo.id(), equipo.nombre(), siembraPorEquipo.get(equipo.id()));
    }

    /** Condición de DEC-292 no cumplida, con el código y las extensiones del {@code 409}. */
    private record Bloqueo(String codigo, String mensaje, Map<String, Object> extensiones) {

        BloqueoDto dto() {
            return new BloqueoDto(codigo, mensaje);
        }

        ReglaNegocioException excepcion() {
            ReglaNegocioException error = ReglaNegocioException.conflicto(codigo, mensaje);
            extensiones.forEach(error::con);
            return error;
        }
    }
}

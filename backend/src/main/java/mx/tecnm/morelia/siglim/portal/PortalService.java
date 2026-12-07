package mx.tecnm.morelia.siglim.portal;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consultas del portal público (M-11): la estructura de la temporada, la programación, los
 * resultados y la tabla de posiciones, solo con lo publicado y sin datos personales (RF-056,
 * VAL-014, RNF-012).
 *
 * <ul>
 *   <li><b>Sin autorización por permiso.</b> El portal es para el Usuario público, sin cuenta: no hay
 *       permiso que exigir. La protección la da la base de datos: la cadena de seguridad del portal
 *       ignora el token (DEC-246), así que la transacción corre siempre como {@code siglim_publico},
 *       que solo lee las vistas {@code v_publica_*} y {@code calcular_tabla()} (ADR-0014).</li>
 *   <li><b>Liga activa</b> ({@code SIGLIM_LIGA_ID}, ADR-0011): toda consulta filtra por ella.</li>
 *   <li><b>Rango de fechas</b> (DEC-248, DEC-249): {@code desde} y {@code hasta} son días inclusive en
 *       {@code America/Mexico_City}. Sin ninguno, la programación usa de lunes a domingo de la semana
 *       actual y los resultados los últimos 7 días (hoy incluido) <b>[PROPUESTA]</b>; con uno solo, el
 *       otro queda 6 días después o antes. {@code hasta} anterior a {@code desde} o un rango de más de
 *       31 días <b>[PROPUESTA]</b> responden {@code 400 VALIDACION} con el campo en {@code errores}.</li>
 *   <li><b>Sin {@code CANCELADO}</b> en la programación (DEC-248) <b>[PROPUESTA]</b>: «Regenerar»
 *       cancela partidos sin borrarlos (DEC-181).</li>
 *   <li><b>Tabla</b> (DEC-250): {@code 404} si el grupo no pertenece a una temporada publicada, igual
 *       que si no existe (VAL-024).</li>
 *   <li><b>Estadísticas de jugador</b> (B-17.1, DEC-273): el mismo {@code 404}; solo los jugadores con
 *       consentimiento no revocado de difusión, con nombre y primer apellido (RF-145).</li>
 *   <li><b>Calendario, comunicados, sanciones y equipos</b> (B-26.1, DEC-276 a DEC-279): el calendario
 *       exige {@code grupoId} y responde el mismo {@code 404} que la tabla; los comunicados se paginan
 *       (10 por defecto, hasta 50) con un resumen del cuerpo; las sanciones nunca llevan CURP, folio ni
 *       monto; los equipos son los de la temporada vigente o los del grupo pedido.</li>
 * </ul>
 *
 * <p>Refs: H-19.1, B-26.1, DEF-16, RF-056, RF-082 a RF-089, VAL-014, RNF-002, RNF-012, DEC-246 a DEC-251,
 * DEC-273, DEC-276 a DEC-279, RF-145, ADR-0014
 */
@Service
@Transactional(readOnly = true)
public class PortalService {

    /** Zona de la liga: define «hoy», la semana y los límites de cada día (convenciones de API §1). */
    static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    /** [PROPUESTA] DEC-248: rango máximo, en días inclusive; cubre la vista mensual. */
    static final int DIAS_MAXIMOS = 31;

    /** Días de un rango con un solo extremo y de los resultados por defecto (DEC-248, DEC-249). */
    static final int DIAS_SEMANA = 7;

    /** [PROPUESTA] DEC-277: comunicados por página por defecto y como máximo. */
    static final int TAMANO_COMUNICADOS = 10;
    static final int TAMANO_MAXIMO_COMUNICADOS = 50;

    /** [PROPUESTA] DEC-277: caracteres del resumen de un comunicado, con la elipsis incluida. */
    static final int LARGO_RESUMEN = 200;
    private static final String ELIPSIS = "…";

    private final PortalRepository repositorio;
    private final Clock reloj;
    private final UUID ligaId;

    public PortalService(PortalRepository repositorio, Clock reloj, SiglimPropiedades propiedades) {
        this.repositorio = repositorio;
        this.reloj = reloj;
        this.ligaId = propiedades.ligaId();
    }

    /**
     * La temporada {@code ACTIVA} o, si no hay, la {@code CERRADA} más reciente, con sus categorías
     * por orden y sus grupos por nombre (DEC-247).
     *
     * @throws RecursoNoEncontradoException si la liga no tiene ninguna temporada publicada
     */
    public TemporadaPublicaDto temporada() {
        List<FilaEstructura> filas = repositorio.estructuraVigente(ligaId);
        if (filas.isEmpty()) {
            throw new RecursoNoEncontradoException("temporada publicada de la liga");
        }
        FilaEstructura primera = filas.getFirst();
        Map<UUID, List<GrupoPublicoDto>> grupos = new LinkedHashMap<>();
        Map<UUID, FilaEstructura> categorias = new LinkedHashMap<>();
        for (FilaEstructura fila : filas) {
            if (fila.categoriaId() == null) {
                continue;
            }
            categorias.putIfAbsent(fila.categoriaId(), fila);
            List<GrupoPublicoDto> deLaCategoria = grupos.computeIfAbsent(fila.categoriaId(), id -> new ArrayList<>());
            if (fila.grupoId() != null) {
                deLaCategoria.add(new GrupoPublicoDto(fila.grupoId(), fila.grupo()));
            }
        }
        List<CategoriaPublicaDto> lista = categorias.values().stream()
                .map(fila -> new CategoriaPublicaDto(fila.categoriaId(), fila.categoria(), fila.categoriaTipo(),
                        fila.categoriaOrden(), List.copyOf(grupos.get(fila.categoriaId()))))
                .toList();
        return new TemporadaPublicaDto(primera.temporadaId(), primera.temporada(), primera.temporadaEstado(),
                primera.fechaInicio(), primera.fechaFin(), primera.parametrosDemo(), lista);
    }

    /**
     * Partidos de las jornadas publicadas en el rango, sin los {@code CANCELADO} (RF-082, DEC-248).
     * Por defecto, de lunes a domingo de la semana actual. Sin {@code grupoId} ni {@code equipoId}, solo los
     * de la temporada vigente de {@link #temporada()} (DEF-16).
     *
     * @param equipoId filtra al equipo como local o como visitante
     */
    public ProgramacionPublicaDto programacion(LocalDate desde, LocalDate hasta, UUID categoriaId, UUID grupoId,
            UUID equipoId) {
        LocalDate lunes = hoy().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Rango rango = rango(desde, hasta, lunes, lunes.plusDays(DIAS_SEMANA - 1L));
        return new ProgramacionPublicaDto(rango.desde(), rango.hasta(),
                repositorio.programacion(ligaId, consulta(rango, categoriaId, grupoId, equipoId)));
    }

    /**
     * Resultados oficiales vigentes de los partidos del rango, del más reciente al más antiguo
     * (RF-083, DEC-249). Por defecto, los últimos 7 días con hoy incluido.
     */
    public ResultadosPublicosDto resultados(LocalDate desde, LocalDate hasta, UUID categoriaId, UUID grupoId,
            UUID equipoId) {
        LocalDate hoy = hoy();
        Rango rango = rango(desde, hasta, hoy.minusDays(DIAS_SEMANA - 1L), hoy);
        return new ResultadosPublicosDto(rango.desde(), rango.hasta(),
                repositorio.resultados(ligaId, consulta(rango, categoriaId, grupoId, equipoId)));
    }

    /**
     * Tabla de posiciones del grupo con {@code calcular_tabla()} (RF-084, RN-022, DEC-250).
     *
     * @throws RecursoNoEncontradoException si el grupo no existe o su temporada no está publicada
     */
    public TablaPublicaDto tabla(UUID grupoId) {
        FilaEstructura grupo = repositorio.grupoPublicado(ligaId, grupoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("grupo publicado " + grupoId));
        return new TablaPublicaDto(
                new ReferenciaPublicaDto(grupo.temporadaId(), grupo.temporada()),
                new ReferenciaPublicaDto(grupo.categoriaId(), grupo.categoria()),
                new ReferenciaPublicaDto(grupo.grupoId(), grupo.grupo()),
                grupo.parametrosDemo(),
                repositorio.tabla(grupoId));
    }

    /**
     * Estadísticas de jugador del grupo publicado, solo de quien dio consentimiento de difusión (RF-054,
     * RF-145, DEC-273).
     *
     * @throws RecursoNoEncontradoException si el grupo no existe o su temporada no está publicada
     */
    public EstadisticasJugadorPublicasDto estadisticasJugador(UUID grupoId) {
        FilaEstructura grupo = repositorio.grupoPublicado(ligaId, grupoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("grupo publicado " + grupoId));
        return new EstadisticasJugadorPublicasDto(
                new ReferenciaPublicaDto(grupo.temporadaId(), grupo.temporada()),
                new ReferenciaPublicaDto(grupo.categoriaId(), grupo.categoria()),
                new ReferenciaPublicaDto(grupo.grupoId(), grupo.grupo()),
                repositorio.estadisticasJugador(ligaId, grupoId));
    }

    // ── Calendario (B-26.1, DEC-276) ─────────────────────────────────────────────────────────

    /**
     * Toda la temporada del grupo agrupada por jornada publicada (RF-085, DEC-276): las de fase regular
     * primero y por número; en cada una, los partidos por inicio (sin los {@code CANCELADO}) con su
     * resultado oficial vigente y después los descansos (RF-037).
     *
     * @param grupoId obligatorio
     * @throws ReglaNegocioException 400 {@code VALIDACION} sin {@code grupoId}
     * @throws RecursoNoEncontradoException si el grupo no existe o su temporada no está publicada
     */
    public CalendarioPublicoDto calendario(UUID grupoId) {
        if (grupoId == null) {
            throw invalida("grupoId", "Indica el grupo del calendario.");
        }
        FilaEstructura grupo = repositorio.grupoPublicado(ligaId, grupoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("grupo publicado " + grupoId));
        Map<UUID, List<PartidoCalendarioDto>> porJornada = new LinkedHashMap<>();
        for (FilaCalendario fila : repositorio.partidosCalendario(ligaId, grupoId)) {
            porJornada.computeIfAbsent(fila.jornadaId(), id -> new ArrayList<>()).add(fila.partido());
        }
        for (FilaCalendario fila : repositorio.descansos(ligaId, grupoId)) {
            porJornada.computeIfAbsent(fila.jornadaId(), id -> new ArrayList<>()).add(fila.partido());
        }
        List<JornadaCalendarioDto> jornadas = repositorio.jornadasPublicadas(ligaId, grupoId).stream()
                .map(j -> new JornadaCalendarioDto(j.id(), j.numero(), j.faseFinal(), j.fechaInicio(), j.fechaFin(),
                        porJornada.getOrDefault(j.id(), List.of())))
                .toList();
        return new CalendarioPublicoDto(new GrupoCalendarioDto(grupo.grupoId(), grupo.grupo(),
                new ReferenciaPublicaDto(grupo.categoriaId(), grupo.categoria())), jornadas);
    }

    // ── Comunicados (B-26.1, DEC-277) ────────────────────────────────────────────────────────

    /**
     * Comunicados publicados, del más reciente al más antiguo, con un resumen del cuerpo (RF-086, DEC-277).
     *
     * @param pagina desde 0
     * @param tamano de 1 a {@value #TAMANO_MAXIMO_COMUNICADOS}
     * @throws ReglaNegocioException 400 {@code VALIDACION} si la página o el tamaño no son válidos
     */
    public Pagina<ComunicadoResumenDto> comunicados(int pagina, int tamano) {
        if (pagina < 0) {
            throw invalida("pagina", "La página empieza en 0.");
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO_COMUNICADOS) {
            throw invalida("tamano", "El tamaño va de 1 a " + TAMANO_MAXIMO_COMUNICADOS + ".");
        }
        List<ComunicadoResumenDto> contenido = repositorio.comunicados(ligaId, (long) pagina * tamano, tamano).stream()
                .map(c -> new ComunicadoResumenDto(c.id(), c.titulo(), resumen(c.cuerpo()), c.publicadoEn()))
                .toList();
        return Pagina.de(contenido, pagina, tamano, repositorio.contarComunicados(ligaId));
    }

    /**
     * Comunicado publicado completo (RF-086, DEC-277).
     *
     * @throws RecursoNoEncontradoException si no existe, no es de la liga o no está {@code PUBLICADO}
     */
    public ComunicadoPublicoDto comunicado(UUID comunicadoId) {
        return repositorio.comunicado(ligaId, comunicadoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("comunicado publicado " + comunicadoId));
    }

    /**
     * Resumen de un comunicado (DEC-277): el cuerpo con los espacios y saltos de línea juntados en uno;
     * si pasa de {@value #LARGO_RESUMEN} caracteres, se corta en el último espacio que deja el texto y
     * «…» dentro de ese largo, sin partir palabras (solo una palabra más larga que el límite se corta).
     */
    static String resumen(String cuerpo) {
        String texto = cuerpo == null ? "" : cuerpo.strip().replaceAll("\\s+", " ");
        if (texto.length() <= LARGO_RESUMEN) {
            return texto;
        }
        int limite = LARGO_RESUMEN - ELIPSIS.length();
        int corte = texto.charAt(limite) == ' ' ? limite : texto.lastIndexOf(' ', limite);
        if (corte <= 0) {
            corte = Character.isHighSurrogate(texto.charAt(limite - 1)) ? limite - 1 : limite;
        }
        return texto.substring(0, corte).stripTrailing() + ELIPSIS;
    }

    // ── Sanciones (B-26.1, DEC-278) ──────────────────────────────────────────────────────────

    /**
     * Sanciones vigentes y publicadas, de la más reciente a la más antigua (RF-087, DEC-278). Sin CURP,
     * folio del expediente ni monto; el jugador con nombre solo si consintió la difusión (RF-145).
     *
     * @param categoriaId categoría del catálogo; {@code null} para todas
     * @param equipoId equipo sancionado o del jugador sancionado; {@code null} para todos
     */
    public List<SancionPublicaDto> sanciones(UUID categoriaId, UUID equipoId) {
        return repositorio.sanciones(ligaId, categoriaId, equipoId);
    }

    // ── Equipos (B-26.1, DEC-279) ────────────────────────────────────────────────────────────

    /**
     * Equipos activos de la temporada publicada (RF-088, DEC-279): con {@code grupoId}, los de ese grupo
     * si su temporada está publicada; sin él, los de la temporada vigente de {@link #temporada()}.
     */
    public List<EquipoPublicoDto> equipos(UUID categoriaId, UUID grupoId) {
        return repositorio.equipos(ligaId, categoriaId, grupoId);
    }

    // ── Rango de fechas ─────────────────────────────────────────────────────────────────────

    /** Días inclusive ya validados. */
    record Rango(LocalDate desde, LocalDate hasta) {
    }

    /**
     * Completa y valida el rango (DEC-248): sin extremos usa el predeterminado; con uno solo, el otro
     * queda a 6 días; {@code hasta} no puede ser anterior a {@code desde} ni el rango pasar de
     * {@value #DIAS_MAXIMOS} días.
     */
    static Rango rango(LocalDate desde, LocalDate hasta, LocalDate desdePredeterminado,
            LocalDate hastaPredeterminado) {
        LocalDate inicio = desde;
        LocalDate fin = hasta;
        if (inicio == null && fin == null) {
            inicio = desdePredeterminado;
            fin = hastaPredeterminado;
        } else if (fin == null) {
            fin = inicio.plusDays(DIAS_SEMANA - 1L);
        } else if (inicio == null) {
            inicio = fin.minusDays(DIAS_SEMANA - 1L);
        }
        if (fin.isBefore(inicio)) {
            throw invalida("hasta", "La fecha final no puede ser anterior a la inicial.");
        }
        if (ChronoUnit.DAYS.between(inicio, fin) + 1 > DIAS_MAXIMOS) {
            throw invalida("hasta", "Consulta un rango de " + DIAS_MAXIMOS + " días como máximo.");
        }
        return new Rango(inicio, fin);
    }

    /** El rango como instantes: desde las 00:00 de {@code desde} hasta las 00:00 del día siguiente a {@code hasta}. */
    private static ConsultaPortal consulta(Rango rango, UUID categoriaId, UUID grupoId, UUID equipoId) {
        OffsetDateTime desde = rango.desde().atStartOfDay(ZONA_DE_NEGOCIO).toOffsetDateTime();
        OffsetDateTime hasta = rango.hasta().plusDays(1).atStartOfDay(ZONA_DE_NEGOCIO).toOffsetDateTime();
        return new ConsultaPortal(desde, hasta, categoriaId, grupoId, equipoId);
    }

    private LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ZONA_DE_NEGOCIO));
    }

    private static ReglaNegocioException invalida(String campo, String mensaje) {
        return ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION, mensaje)
                .con("errores", List.of(Map.of("campo", campo, "mensaje", mensaje)));
    }
}

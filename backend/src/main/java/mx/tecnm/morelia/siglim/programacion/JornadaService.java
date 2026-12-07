package mx.tecnm.morelia.siglim.programacion;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
import mx.tecnm.morelia.siglim.programacion.JornadaRepository.CanchaDeLiga;
import mx.tecnm.morelia.siglim.programacion.JornadaRepository.DatosJornada;
import mx.tecnm.morelia.siglim.programacion.JornadaRepository.DatosPartido;
import mx.tecnm.morelia.siglim.programacion.JornadaRepository.EquipoDeLiga;
import mx.tecnm.morelia.siglim.programacion.JornadaRepository.GrupoDeLiga;
import mx.tecnm.morelia.siglim.programacion.PartidoDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.programacion.ValidadorLocalia.Advertencia;
import mx.tecnm.morelia.siglim.programacion.VerificacionJornadaDto.Aviso;
import mx.tecnm.morelia.siglim.programacion.eventos.JornadaPublicada;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Programación manual de jornadas y partidos (M-07.1, H-12.1).
 *
 * <ul>
 *   <li><b>Alcance.</b> La jornada y el partido son recursos de la liga: se crean y se ajustan con
 *       {@code programacion.jornada:EDITAR} en el ámbito {@code LIGA}. La consulta usa
 *       {@code programacion.jornada:CONSULTAR}, tal como define la tabla de convenciones de API §6.7
 *       (el listado del módulo usa {@code EDITAR}).</li>
 *   <li><b>Solo en borrador.</b> Se registra un partido y se ajusta solo mientras su jornada está en
 *       {@code BORRADOR}; en revisión o publicada responde {@code 409 RF-090}, porque lo que se
 *       aprueba debe ser lo que se publica (ERS §4.3.6).</li>
 *   <li><b>Ajuste con motivo (RF-040, RN-018).</b> Todo cambio de equipos, cancha o inicio exige
 *       motivo de al menos 10 caracteres ({@code 400 RN-021}); queda en la auditoría y el servicio
 *       fija el motivo de la operación para los triggers. Un {@code PATCH} sin cambios no escribe ni
 *       audita, salvo que traiga solo {@code motivoAceptacion}: entonces registra la aceptación de la
 *       advertencia de localía sin tocar el resto del partido (B-15.2).</li>
 *   <li><b>Conflictos duros (RF-039, VAL-003 a VAL-006).</b> {@link ValidadorConflictos} rechaza,
 *       antes de escribir, el equipo duplicado, la cancha ocupada, la cancha inactiva o restringida y
 *       el equipo dado de baja o sancionado, con un mensaje que nombra el otro partido, la cancha y
 *       el horario. El trigger {@code tg_partidos_programacion} y la restricción GiST siguen siendo
 *       la última garantía ante una carrera entre dos peticiones.</li>
 *   <li><b>Verificación sin guardar (H-12.3).</b> {@code POST /jornadas/{id}/verificacion} revisa
 *       todos los partidos con la misma regla del alta y el ajuste y devuelve cada conflicto con su
 *       partido, y en {@code advertencias} las de localía de {@link ValidadorLocalia}.</li>
 *   <li><b>Localía (B-15.1, RF-120, VAL-027, DEC-34).</b> Si el partido no respeta la localía, el
 *       alta y el ajuste exigen {@code motivoAceptacion} de al menos 10 caracteres; sin él responden
 *       {@code 409 VAL-027} con la explicación y las extensiones {@code aceptable: true} y
 *       {@code advertencias} (convenciones de API §3.1). El motivo se
 *       guarda en {@code partidos.motivo_localia} y se audita como {@code ACEPTAR_LOCALIA}. Las
 *       advertencias no impiden enviar la jornada a aprobación. Desde B-15.2, un ajuste que solo
 *       trae {@code motivoAceptacion} registra la aceptación sin cambiar el partido.</li>
 *   <li><b>Publicación (H-13.1, RF-121, RF-090).</b> {@code BORRADOR → REVISION → PUBLICADO}, con
 *       la devolución {@code REVISION → BORRADOR}. El envío exige {@code programacion.jornada:ENVIAR},
 *       al menos un partido vigente y ningún conflicto duro ({@code 409 RF-039} con la lista). El
 *       dictamen exige {@code programacion.jornada:APROBAR}; devolver exige observaciones
 *       ({@code 400 RF-121}). El trigger {@code tg_jornadas_publicacion} valida la misma máquina de
 *       estados y deja cada paso en {@code historial_publicacion}.</li>
 *   <li><b>Separación de funciones (RF-121, RN-053).</b> Quien programa no aprueba: se rechaza con
 *       {@code 403 RF-121} si quien dictamina creó o envió la jornada, o si además tiene
 *       {@code programacion.jornada:EDITAR} (par incompatible del Apéndice E). La restricción
 *       {@code ck_jornadas_aprobacion} es la última garantía.</li>
 *   <li><b>Auditoría (RF-093).</b> {@code REGISTRAR_JORNADA}, {@code REGISTRAR_PARTIDO},
 *       {@code AJUSTAR_PARTIDO}, {@code ENVIAR_JORNADA_A_APROBACION}, {@code APROBAR_JORNADA} y
 *       {@code DEVOLVER_JORNADA} y {@code ACEPTAR_LOCALIA} en M-07, con identificadores y sin datos
 *       personales.</li>
 *   <li><b>Partidos de la liguilla (B-25.2, RF-080, DEC-296).</b> En una jornada de fase cada partido
 *       es de una llave ({@code llaveId}): de la misma fase, con sus dos equipos y sin ganador, con el
 *       equipo A de local y el B de visitante, y sin otro partido no cancelado. No se evalúa la localía
 *       (la fija la siembra, DEC-293); los conflictos duros sí. El {@code PATCH} no cambia los equipos
 *       de un partido de llave ({@code 422 RF-080}); la cancha y el inicio sí se ajustan.</li>
 * </ul>
 *
 * <p>Refs: H-12.1, H-12.3, H-13.1, B-15.1, B-25.2, B-30, RF-136, RF-033, RF-036, RF-039, RF-040, RF-080, RF-093, RF-090,
 * RF-120, RF-121, RN-018, RN-021, RN-049, RN-053, VAL-003 a VAL-006, VAL-027, DEC-34, DEC-293, DEC-296, ADR-0006,
 * ADR-0007, ADR-0011
 */
@Service
public class JornadaService {

    private static final String CONSULTAR = "programacion.jornada:CONSULTAR";
    private static final String EDITAR = "programacion.jornada:EDITAR";
    private static final String ENVIAR = "programacion.jornada:ENVIAR";
    private static final String APROBAR = "programacion.jornada:APROBAR";
    private static final String MODULO = "M-07";
    private static final String ENTIDAD_JORNADA = "jornadas";
    private static final String ENTIDAD_PARTIDO = "partidos";
    private static final int TAMANO_MAXIMO = 100;
    /** [PROPUESTA] Igual que las demás transiciones y bloqueos: mínimo de las observaciones. */
    private static final int MINIMO_MOTIVO = 10;

    private final JornadaRepository jornadas;
    private final ValidadorConflictos validador;
    private final ValidadorLocalia localia;
    private final Autorizacion autorizacion;
    private final AuditoriaService auditoria;
    private final MotivoOperacion motivoOperacion;
    private final ApplicationEventPublisher eventos;
    private final UUID ligaId;

    JornadaService(JornadaRepository jornadas, ValidadorConflictos validador, ValidadorLocalia localia,
            Autorizacion autorizacion, AuditoriaService auditoria, MotivoOperacion motivoOperacion,
            ApplicationEventPublisher eventos, SiglimPropiedades propiedades) {
        this.jornadas = jornadas;
        this.validador = validador;
        this.localia = localia;
        this.autorizacion = autorizacion;
        this.auditoria = auditoria;
        this.motivoOperacion = motivoOperacion;
        this.eventos = eventos;
        this.ligaId = propiedades.ligaId();
    }

    // ── Jornadas ────────────────────────────────────────────────────────────────────────────────

    /**
     * Jornadas de un grupo, por número (RF-033).
     *
     * @param grupoId filtro obligatorio: la programación se arma por grupo
     * @param estado  filtro opcional por estado de publicación
     * @param pagina  página, desde 0
     * @param tamano  filas por página, de 1 a 100
     * @throws ReglaNegocioException 400 {@code VALIDACION} sin {@code grupoId} o con paginación inválida
     */
    @Transactional(readOnly = true)
    public Pagina<JornadaDto> listar(UUID grupoId, EstadoJornada estado, int pagina, int tamano) {
        autorizacion.exigir(EDITAR, ObjetivoAutorizacion.deLiga());
        if (grupoId == null) {
            throw invalida("Indica el grupo con el filtro grupoId.");
        }
        if (pagina < 0 || tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw invalida("La página empieza en 0 y el tamaño va de 1 a " + TAMANO_MAXIMO + ".");
        }
        jornadas.buscarGrupo(ligaId, grupoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Grupo " + grupoId));

        long desplazamiento = (long) pagina * tamano;
        List<JornadaDto> contenido = jornadas.listarJornadas(ligaId, grupoId, estado, tamano, desplazamiento)
                .stream()
                .map(datos -> aDto(datos, null))
                .toList();
        return Pagina.de(contenido, pagina, tamano, jornadas.contarJornadas(ligaId, grupoId, estado));
    }

    /** Detalle de la jornada con sus partidos ordenados por inicio (RF-033). */
    @Transactional(readOnly = true)
    public JornadaDto consultar(UUID id) {
        autorizacion.exigir(CONSULTAR, ObjetivoAutorizacion.deLiga());
        DatosJornada jornada = jornadas.buscarJornada(ligaId, id).orElseThrow(() -> noExisteJornada(id));
        return conPartidos(jornada);
    }

    /**
     * Revisa todos los partidos de la jornada y devuelve los conflictos duros sin escribir nada
     * (H-12.3, RF-039).
     *
     * <p>Usa {@link ValidadorConflictos#evaluar}, la misma regla que el alta y el ajuste, para que
     * la verificación y el guardado no discrepen. Los partidos cancelados no se revisan: no ocupan
     * cancha ni bloquean equipos. No exige que la jornada esté en {@code BORRADOR} porque es de
     * solo lectura; el alta y el ajuste sí lo exigen.
     *
     * @return los conflictos de todos los partidos y sus advertencias de localía (B-15.1, VAL-027);
     *         una advertencia ya aceptada lo dice en su mensaje
     * @throws RecursoNoEncontradoException si la jornada no existe en la liga
     */
    @Transactional(readOnly = true)
    public VerificacionJornadaDto verificar(UUID id) {
        autorizacion.exigir(EDITAR, ObjetivoAutorizacion.deLiga());
        jornadas.buscarJornada(ligaId, id).orElseThrow(() -> noExisteJornada(id));
        List<DatosPartido> partidos = jornadas.listarPartidos(id);
        return new VerificacionJornadaDto(conflictosDe(validador, partidos), advertenciasDe(localia, partidos));
    }

    /**
     * Advertencias de localía de los partidos vigentes (RF-120, VAL-027). Si el partido ya se aceptó
     * con motivo, el mensaje lo indica para que la pantalla no lo presente como pendiente. También la
     * usa la verificación de la fecha completa (H-35.1, DEC-175).
     */
    static List<Aviso> advertenciasDe(ValidadorLocalia localia, List<DatosPartido> partidos) {
        List<Aviso> advertencias = new ArrayList<>();
        for (DatosPartido partido : partidos) {
            // Un partido de llave no tiene advertencia de localía: la localía la fija la siembra (DEC-296).
            if (partido.estado() == EstadoPartido.CANCELADO || partido.llaveId() != null) {
                continue;
            }
            EquipoDeLiga local = new EquipoDeLiga(partido.equipoLocalId(), partido.equipoLocalNombre(),
                    partido.grupoId(), partido.clubLocalId(), partido.equipoLocalEstado());
            String aceptada = partido.motivoLocalia() == null ? ""
                    : " Aceptada con el motivo de localía registrado.";
            for (Advertencia advertencia :
                    localia.evaluar(partido.grupoId(), partido.jornadaId(), local, partido.canchaId())) {
                advertencias.add(new Aviso(partido.id(), ValidadorLocalia.CODIGO, advertencia.mensaje() + aceptada));
            }
        }
        return advertencias;
    }

    /**
     * Conflictos duros de los partidos vigentes, con la misma regla del alta y el ajuste (RF-039).
     * También la usan la verificación y el envío de la fecha completa (H-35.1, DEC-175).
     */
    static List<Aviso> conflictosDe(ValidadorConflictos validador, List<DatosPartido> partidos) {
        List<Aviso> conflictos = new ArrayList<>();
        for (DatosPartido partido : partidos) {
            if (partido.estado() == EstadoPartido.CANCELADO) {
                continue;
            }
            EquipoDeLiga local = new EquipoDeLiga(partido.equipoLocalId(),
                    partido.equipoLocalNombre(), partido.grupoId(), partido.clubLocalId(),
                    partido.equipoLocalEstado());
            EquipoDeLiga visitante = new EquipoDeLiga(partido.equipoVisitanteId(),
                    partido.equipoVisitanteNombre(), partido.grupoId(), partido.clubVisitanteId(),
                    partido.equipoVisitanteEstado());
            CanchaDeLiga cancha = new CanchaDeLiga(partido.canchaId(), partido.canchaNombre(),
                    partido.canchaActiva());
            for (ValidadorConflictos.Conflicto conflicto : validador.evaluar(partido.grupoId(),
                    partido.id(), local, visitante, cancha, partido.inicio())) {
                conflictos.add(new Aviso(partido.id(), conflicto.codigo(), conflicto.mensaje()));
            }
        }
        return conflictos;
    }

    /**
     * Registra una jornada en {@code BORRADOR} con la autoría de la sesión (RF-033).
     *
     * <p>Orden: permiso → datos del cuerpo ({@code 400}) → grupo de la liga ({@code 422}) → fase del
     * mismo grupo ({@code 422}) → número libre ({@code 409 DUPLICADO}).
     */
    @Transactional
    public JornadaDto crear(CrearJornadaRequest peticion) {
        autorizacion.exigir(EDITAR, ObjetivoAutorizacion.deLiga());
        if (peticion == null || peticion.grupoId() == null) {
            throw invalida("El grupo de la jornada es obligatorio.");
        }
        int numero = numeroValido(peticion.numero());
        GrupoDeLiga grupo = jornadas.buscarGrupo(ligaId, peticion.grupoId())
                .orElseThrow(() -> referenciaInvalida("El grupo indicado no existe en la liga."));
        if (peticion.faseId() != null && !jornadas.faseDelGrupo(grupo.id(), peticion.faseId())) {
            throw referenciaInvalida("La fase indicada no pertenece al grupo de la jornada.");
        }
        if (jornadas.existeNumero(grupo.id(), peticion.faseId(), numero)) {
            throw ReglaNegocioException.conflicto(ErroresTecnicos.DUPLICADO,
                    "El grupo ya tiene la jornada " + numero
                            + (peticion.faseId() == null ? "" : " en esa fase") + ".");
        }

        UUID id = jornadas.insertarJornada(grupo.id(), peticion.faseId(), numero,
                UsuarioActual.idRequerido());

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("grupoId", grupo.id().toString());
        if (peticion.faseId() != null) {
            detalle.put("faseId", peticion.faseId().toString());
        }
        detalle.put("numero", numero);
        detalle.put("estado", EstadoJornada.BORRADOR.name());
        auditar("REGISTRAR_JORNADA", ENTIDAD_JORNADA, id, null, detalle);
        return aDto(buscarJornada(id), List.of());
    }

    // ── Publicación (H-13.1) ────────────────────────────────────────────────────────────────────

    /**
     * Envía a aprobación del Presidente una jornada en {@code BORRADOR} (RF-121, RF-090).
     *
     * <p>Orden: permiso → jornada existe ({@code 404}) → no es de una fecha de programación
     * ({@code 409 RF-090}, DEC-175) → en borrador ({@code 409 RF-090}) → con al
     * menos un partido vigente ({@code 409 RF-121}) → sin conflictos duros ({@code 409 RF-039} con la
     * extensión {@code conflictos}, como la verificación). La jornada queda bloqueada para que ningún
     * alta o ajuste se cruce con el envío.
     *
     * @return la jornada en {@code REVISION} con sus partidos
     */
    @Transactional
    public JornadaDto enviarAAprobacion(UUID id) {
        autorizacion.exigir(ENVIAR, ObjetivoAutorizacion.deLiga());
        DatosJornada jornada = jornadas.buscarJornadaParaActualizar(ligaId, id)
                .orElseThrow(() -> noExisteJornada(id));
        exigirJornadaSinFecha(jornada, "se envía a aprobación");
        if (jornada.estadoPublicacion() != EstadoJornada.BORRADOR) {
            throw ReglaNegocioException.conflicto("RF-090",
                    "Solo una jornada en borrador se envía a aprobación; la jornada " + jornada.numero()
                            + " está " + jornada.estadoPublicacion().texto() + ".");
        }
        List<DatosPartido> partidos = jornadas.listarPartidos(id);
        long vigentes = partidos.stream().filter(p -> p.estado() != EstadoPartido.CANCELADO).count();
        if (vigentes == 0) {
            // [PROPUESTA] El ERS no lo dice expresamente: una jornada sin partidos no se somete a aprobación.
            throw ReglaNegocioException.conflicto("RF-121",
                    "La jornada " + jornada.numero() + " no tiene partidos programados; registra al menos uno "
                            + "antes de enviarla a aprobación.");
        }
        List<Aviso> conflictos = conflictosDe(validador, partidos);
        if (!conflictos.isEmpty()) {
            throw ReglaNegocioException.conflicto("RF-039",
                    "La jornada tiene " + conflictos.size() + (conflictos.size() == 1 ? " conflicto" : " conflictos")
                            + " sin resolver: " + conflictos.getFirst().mensaje())
                    .con("conflictos", conflictos);
        }

        if (jornadas.enviarAAprobacion(id, UsuarioActual.idRequerido()) == 0) {
            throw cambioConcurrente();
        }

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("estadoAnterior", EstadoJornada.BORRADOR.name());
        detalle.put("estado", EstadoJornada.REVISION.name());
        detalle.put("partidos", vigentes);
        auditar("ENVIAR_JORNADA_A_APROBACION", ENTIDAD_JORNADA, id, null, detalle);
        return conPartidos(buscarJornada(id));
    }

    /**
     * Aplica el dictamen del Presidente sobre una jornada en {@code REVISION} (RF-121, CU-007).
     *
     * <p>Orden: permiso → jornada existe ({@code 404}) → no es de una fecha de programación
     * ({@code 409 RF-090}, DEC-175) → en revisión ({@code 409 RF-090}) →
     * decisión presente ({@code 400}) → separación de funciones ({@code 403 RF-121}) → observaciones
     * de la devolución ({@code 400 RF-121}).
     *
     * <ul>
     *   <li>{@link DecisionJornada#PUBLICADO} fija {@code aprobada_por} y {@code aprobada_en}; el
     *       trigger fija {@code publicada_en} y la jornada aparece en {@code v_publica_programacion}.
     *       Las observaciones son opcionales. Publica {@link JornadaPublicada} en la misma
     *       transacción: {@code tesoreria} genera los cobros de la jornada (B-30, RF-136) y, si
     *       falla, la publicación se revierte.</li>
     *   <li>{@link DecisionJornada#BORRADOR} exige observaciones de al menos 10 caracteres, las
     *       guarda y las fija como motivo para que el trigger registre la devolución.</li>
     * </ul>
     */
    @Transactional
    public JornadaDto resolver(UUID id, ResolverJornadaRequest peticion) {
        autorizacion.exigir(APROBAR, ObjetivoAutorizacion.deLiga());
        DatosJornada jornada = jornadas.buscarJornadaParaActualizar(ligaId, id)
                .orElseThrow(() -> noExisteJornada(id));
        exigirJornadaSinFecha(jornada, "se aprueba o se devuelve");
        if (jornada.estadoPublicacion() != EstadoJornada.REVISION) {
            throw ReglaNegocioException.conflicto("RF-090",
                    "Solo una jornada en revisión se aprueba o se devuelve; la jornada " + jornada.numero()
                            + " está " + jornada.estadoPublicacion().texto() + ".");
        }
        DecisionJornada decision = peticion == null ? null : peticion.decision();
        if (decision == null) {
            throw invalida("Indica si la jornada se publica o se devuelve.");
        }
        UUID perfil = UsuarioActual.idRequerido();
        exigirSeparacionDeFunciones(jornada, perfil);

        if (decision == DecisionJornada.PUBLICADO) {
            String nota = textoOpcional(peticion.observaciones());
            if (nota != null) {
                motivoOperacion.fijar(nota);
            }
            if (jornadas.resolver(id, EstadoJornada.PUBLICADO, perfil, nota) == 0) {
                throw cambioConcurrente();
            }
            auditarDictamen("APROBAR_JORNADA", id, EstadoJornada.PUBLICADO, null);
            eventos.publishEvent(new JornadaPublicada(ligaId, id, perfil));
        } else {
            String motivo = observacionesValidas(peticion.observaciones());
            motivoOperacion.fijar(motivo);
            if (jornadas.resolver(id, EstadoJornada.BORRADOR, null, motivo) == 0) {
                throw cambioConcurrente();
            }
            auditarDictamen("DEVOLVER_JORNADA", id, EstadoJornada.BORRADOR, motivo);
        }
        return conPartidos(buscarJornada(id));
    }

    /**
     * Una jornada de una fecha de programación cambia de estado solo con su fecha completa (DEC-175):
     * {@code POST /fechas/{id}/envio} y {@code /resolucion}. Los endpoints por jornada quedan para las
     * fases finales y las jornadas manuales. [PROPUESTA] Se responde {@code 409 RF-090}, como las demás
     * transiciones de publicación que el estado no admite.
     */
    private void exigirJornadaSinFecha(DatosJornada jornada, String accion) {
        jornadas.numeroDeFecha(jornada.id()).ifPresent(numero -> {
            throw ReglaNegocioException.conflicto("RF-090",
                    "La jornada " + jornada.numero() + " es parte de la fecha " + numero
                            + ": la fecha completa " + accion + " desde la vista por fecha.");
        });
    }

    /**
     * Quien programa no aprueba (RF-121, Apéndice E): ni quien creó o envió la jornada, ni quien
     * tiene además el permiso de editarla, aunque sus permisos vengan de otro rol.
     */
    private void exigirSeparacionDeFunciones(DatosJornada jornada, UUID perfil) {
        if (perfil.equals(jornada.enviadaPor()) || perfil.equals(jornada.creadoPor())) {
            throw ReglaNegocioException.prohibida("RF-121",
                    "Quien programó la jornada no puede dictaminarla: la aprobación corresponde al Presidente.");
        }
        if (autorizacion.permite(EDITAR, ObjetivoAutorizacion.deLiga())) {
            throw ReglaNegocioException.prohibida("RF-121",
                    "Tu cuenta también puede editar la programación; quien programa no puede aprobar la jornada.");
        }
    }

    private void auditarDictamen(String accion, UUID id, EstadoJornada estado, String motivo) {
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("estadoAnterior", EstadoJornada.REVISION.name());
        detalle.put("estado", estado.name());
        auditar(accion, ENTIDAD_JORNADA, id, motivo, detalle);
    }

    /** Detalle con partidos y, si la jornada es de una fecha de programación, su número (H-35.2). */
    private JornadaDto conPartidos(DatosJornada jornada) {
        return aDto(jornada, jornadas.listarPartidos(jornada.id()).stream().map(JornadaService::aDto).toList(),
                jornadas.numeroDeFecha(jornada.id()).orElse(null));
    }

    /** El {@code UPDATE} condicionado no encontró el estado leído con candado: no debería ocurrir. */
    private static ReglaNegocioException cambioConcurrente() {
        return ReglaNegocioException.conflicto("RF-090",
                "La jornada cambió de estado mientras se procesaba; vuelve a consultarla.");
    }

    private static String observacionesValidas(String observaciones) {
        String texto = observaciones == null ? "" : observaciones.strip();
        if (texto.length() < MINIMO_MOTIVO) {
            throw ReglaNegocioException.invalida("RF-121",
                    "Escribe observaciones de al menos " + MINIMO_MOTIVO
                            + " caracteres para devolver la jornada al Programador.");
        }
        return texto;
    }

    private static String textoOpcional(String texto) {
        return texto == null || texto.isBlank() ? null : texto.strip();
    }

    // ── Partidos ────────────────────────────────────────────────────────────────────────────────

    /**
     * Registra un partido {@code PROGRAMADO} en una jornada en {@code BORRADOR} (RF-033, RF-036).
     *
     * <p>Orden: permiso → jornada existe ({@code 404}) → jornada en borrador ({@code 409 RF-090}) →
     * cuerpo ({@code 400}) → equipos del grupo ({@code 422 RF-033}) → cancha de la liga ({@code 422})
     * → emparejamiento pendiente, si viene ({@code 422}/{@code 409}, H-35.1) → llave de la liguilla
     * ({@code 422}/{@code 409}, B-25.2, ver {@link #llaveProgramable}) → conflictos duros
     * ({@code 409 VAL-003} a {@code VAL-006}) → localía sin motivo ({@code 409 VAL-027}; no se evalúa
     * en un partido de llave).
     *
     * <p>Con {@code emparejamientoId}, el partido queda ligado al emparejamiento y se limpia la causa
     * por la que no se asignó (DEC-180). Con {@code llaveId}, guarda {@code partidos.llave_id} (DEC-296).
     */
    @Transactional
    public PartidoDto registrarPartido(UUID jornadaId, CrearPartidoRequest peticion) {
        autorizacion.exigir(EDITAR, ObjetivoAutorizacion.deLiga());
        DatosJornada jornada = jornadas.buscarJornadaParaActualizar(ligaId, jornadaId)
                .orElseThrow(() -> noExisteJornada(jornadaId));
        exigirBorrador(jornada);
        if (peticion == null) {
            throw invalida("Indica los equipos, la cancha y el inicio del partido.");
        }
        if (Objects.equals(peticion.equipoLocalId(), peticion.equipoVisitanteId())) {
            throw invalida("El equipo local y el visitante deben ser distintos.");
        }
        EquipoDeLiga local = equipoDelGrupo(jornada.grupoId(), peticion.equipoLocalId());
        EquipoDeLiga visitante = equipoDelGrupo(jornada.grupoId(), peticion.equipoVisitanteId());
        if (peticion.inicio() == null) {
            throw invalida("La fecha y hora de inicio son obligatorias.");
        }
        CanchaDeLiga cancha = bloquearCancha(peticion.canchaId());
        UUID emparejamientoId = emparejamientoPendiente(jornada, peticion);
        UUID llaveId = llaveProgramable(jornada, peticion);

        validador.validar(jornada.grupoId(), null, local, visitante, cancha, peticion.inicio());
        List<Advertencia> advertencias = llaveId != null ? List.of()
                : localia.evaluar(jornada.grupoId(), jornada.id(), local, cancha.id());
        String motivoLocalia = motivoLocalia(advertencias, peticion.motivoAceptacion(), null, null);

        UUID id = jornadas.insertarPartido(jornada.id(), local.id(), visitante.id(), peticion.canchaId(),
                peticion.inicio(), motivoLocalia, UsuarioActual.idRequerido(), false, llaveId);
        if (emparejamientoId != null) {
            jornadas.ligarEmparejamiento(emparejamientoId, id);
        }

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("jornadaId", jornada.id().toString());
        detalle.put("equipoLocalId", local.id().toString());
        detalle.put("equipoVisitanteId", visitante.id().toString());
        detalle.put("canchaId", peticion.canchaId().toString());
        if (emparejamientoId != null) {
            detalle.put("emparejamientoId", emparejamientoId.toString());
        }
        if (llaveId != null) {
            detalle.put("llaveId", llaveId.toString());
        }
        auditar("REGISTRAR_PARTIDO", ENTIDAD_PARTIDO, id, null, detalle);
        auditarLocalia(id, jornada.id(), advertencias, motivoLocalia);
        return aDto(buscarPartido(id));
    }

    /**
     * Ajusta equipos, cancha o inicio de un partido de una jornada en {@code BORRADOR} (RF-040).
     *
     * <p>Un campo ausente conserva su valor. Si hay cambios, el motivo es obligatorio
     * ({@code 400 RN-021}) y se registra en la auditoría (RN-018); sin cambios, la petición es
     * inocua, salvo que traiga solo {@code motivoAceptacion}: entonces registra la aceptación de la
     * advertencia de localía sin tocar el partido (B-15.2). Un partido finalizado o cancelado no se
     * modifica ({@code 409 RF-046}). Antes de escribir se repiten los conflictos duros
     * ({@code 409 VAL-003} a {@code VAL-006}), sin contar el propio partido, y la localía
     * ({@code 409 VAL-027}): si el partido sigue sin respetarla y la petición no trae
     * {@code motivoAceptacion}, se conserva el que ya tenía; si ya la respeta, el motivo se borra
     * porque dejó de aplicar.
     *
     * <p>Un partido de llave de la liguilla no cambia de equipos ({@code 422 RF-080}, DEC-296): los fija
     * la llave. Su cancha y su inicio se ajustan con las mismas reglas, sin evaluar la localía.
     */
    @Transactional
    public PartidoDto actualizarPartido(UUID id, ActualizarPartidoRequest peticion) {
        autorizacion.exigir(EDITAR, ObjetivoAutorizacion.deLiga());
        DatosPartido actual = jornadas.buscarPartidoParaActualizar(ligaId, id)
                .orElseThrow(() -> noExistePartido(id));
        if (actual.estadoJornada() != EstadoJornada.BORRADOR) {
            throw ReglaNegocioException.conflicto("RF-090",
                    "Solo se ajusta un partido de una jornada en borrador; la jornada está "
                            + actual.estadoJornada().texto() + ".");
        }
        if (actual.estado() == EstadoPartido.FINALIZADO || actual.estado() == EstadoPartido.CANCELADO) {
            throw ReglaNegocioException.conflicto("RF-046",
                    "El partido está " + actual.estado().name().toLowerCase()
                            + " y ya no se puede ajustar.");
        }

        UUID localId = peticion == null || peticion.equipoLocalId() == null
                ? actual.equipoLocalId() : peticion.equipoLocalId();
        UUID visitanteId = peticion == null || peticion.equipoVisitanteId() == null
                ? actual.equipoVisitanteId() : peticion.equipoVisitanteId();
        UUID canchaId = peticion == null || peticion.canchaId() == null
                ? actual.canchaId() : peticion.canchaId();
        OffsetDateTime inicio = peticion == null || peticion.inicio() == null
                ? actual.inicio() : peticion.inicio();
        boolean deLlave = actual.llaveId() != null;
        if (deLlave && (!localId.equals(actual.equipoLocalId()) || !visitanteId.equals(actual.equipoVisitanteId()))) {
            throw ReglaNegocioException.noProcesable("RF-080",
                    "El partido es de una llave de la liguilla y sus equipos los fija la llave: ajusta solo la "
                            + "cancha o el inicio.");
        }

        List<String> campos = camposCambiados(actual, localId, visitanteId, canchaId, inicio);
        if (campos.isEmpty()) {
            return aceptarLocaliaSinAjuste(actual, peticion);
        }
        if (localId.equals(visitanteId)) {
            throw invalida("El equipo local y el visitante deben ser distintos.");
        }
        String motivo = motivoValido(peticion == null ? null : peticion.motivo());
        EquipoDeLiga local = equipoDelGrupo(actual.grupoId(), localId);
        EquipoDeLiga visitante = equipoDelGrupo(actual.grupoId(), visitanteId);
        CanchaDeLiga cancha = bloquearCancha(canchaId);

        validador.validar(actual.grupoId(), id, local, visitante, cancha, inicio);
        List<Advertencia> advertencias = deLlave ? List.of()
                : localia.evaluar(actual.grupoId(), actual.jornadaId(), local, canchaId);
        String motivoLocalia = motivoLocalia(advertencias, peticion == null ? null : peticion.motivoAceptacion(),
                actual.motivoLocalia(), id);

        motivoOperacion.fijar(motivo);
        jornadas.actualizarPartido(id, local.id(), visitante.id(), canchaId, inicio, motivoLocalia);

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("campos", campos);
        detalle.put("jornadaId", actual.jornadaId().toString());
        auditar("AJUSTAR_PARTIDO", ENTIDAD_PARTIDO, id, motivo, detalle);
        if (!Objects.equals(motivoLocalia, actual.motivoLocalia())) {
            auditarLocalia(id, actual.jornadaId(), advertencias, motivoLocalia);
        }
        return aDto(buscarPartido(id));
    }

    /**
     * Registra la aceptación de una advertencia de localía sin ajustar equipos, cancha ni inicio
     * (B-15.2, RF-120, VAL-027). La fila del partido en F-22 abre el modal de motivo y guarda solo
     * {@code motivo_localia}.
     *
     * <p>Un {@code PATCH} sin cambios y sin {@code motivoAceptacion} sigue siendo inocuo. Con
     * {@code motivoAceptacion} se evalúa la localía con los datos actuales: sin advertencias no hay
     * nada que aceptar y no se escribe; con advertencias, el motivo debe tener al menos 10 caracteres
     * ({@code 409 VAL-027}) y la aceptación se audita como {@code ACEPTAR_LOCALIA}. Repetir el
     * mismo motivo no vuelve a escribir ni a auditar.
     */
    private PartidoDto aceptarLocaliaSinAjuste(DatosPartido actual, ActualizarPartidoRequest peticion) {
        String enviado = peticion == null ? null : peticion.motivoAceptacion();
        if (enviado == null || enviado.isBlank() || actual.llaveId() != null) {
            return aDto(actual);
        }
        EquipoDeLiga local = new EquipoDeLiga(actual.equipoLocalId(), actual.equipoLocalNombre(),
                actual.grupoId(), actual.clubLocalId(), actual.equipoLocalEstado());
        List<Advertencia> advertencias =
                localia.evaluar(actual.grupoId(), actual.jornadaId(), local, actual.canchaId());
        if (advertencias.isEmpty()) {
            // [PROPUESTA] El partido ya respeta la localía: no hay aceptación que registrar.
            return aDto(actual);
        }
        String motivoLocalia = motivoLocalia(advertencias, enviado, actual.motivoLocalia(), actual.id());
        if (Objects.equals(motivoLocalia, actual.motivoLocalia())) {
            return aDto(actual);
        }
        jornadas.actualizarMotivoLocalia(actual.id(), motivoLocalia);
        auditarLocalia(actual.id(), actual.jornadaId(), advertencias, motivoLocalia);
        return aDto(buscarPartido(actual.id()));
    }

    // ── Reglas ─────────────────────────────────────────────────────────────────────────────────

    private DatosJornada buscarJornada(UUID id) {
        return jornadas.buscarJornada(ligaId, id).orElseThrow(() -> noExisteJornada(id));
    }

    private DatosPartido buscarPartido(UUID id) {
        return jornadas.buscarPartido(ligaId, id).orElseThrow(() -> noExistePartido(id));
    }

    private static RecursoNoEncontradoException noExisteJornada(UUID id) {
        return new RecursoNoEncontradoException("Jornada " + id);
    }

    private static RecursoNoEncontradoException noExistePartido(UUID id) {
        return new RecursoNoEncontradoException("Partido " + id);
    }

    private static void exigirBorrador(DatosJornada jornada) {
        if (jornada.estadoPublicacion() != EstadoJornada.BORRADOR) {
            throw ReglaNegocioException.conflicto("RF-090",
                    "Solo se programan partidos de una jornada en borrador; la jornada " + jornada.numero()
                            + " está " + jornada.estadoPublicacion().texto() + ".");
        }
    }

    /**
     * Valida el emparejamiento que el alta manual asigna (H-35.1, DEC-180) y lo deja bloqueado.
     *
     * <ul>
     *   <li>Sin {@code emparejamientoId}: {@code null}, es un partido manual fuera del calendario.</li>
     *   <li>Debe ser de la misma fecha y grupo que la jornada ({@code 422 REFERENCIA_INVALIDA}) y no
     *       un descanso ({@code 422 RF-037}).</li>
     *   <li>Los equipos deben ser los del emparejamiento, con la misma localía
     *       ({@code 422 REFERENCIA_INVALIDA}); invertirla es otro partido, no esta asignación.</li>
     *   <li>Si ya tiene un partido vigente, {@code 409 DUPLICADO}; uno cancelado (DEC-181) no cuenta.</li>
     * </ul>
     */
    private UUID emparejamientoPendiente(DatosJornada jornada, CrearPartidoRequest peticion) {
        if (peticion.emparejamientoId() == null) {
            return null;
        }
        JornadaRepository.EmparejamientoDeJornada emparejamiento = jornadas
                .bloquearEmparejamiento(jornada.id(), peticion.emparejamientoId())
                .orElseThrow(() -> referenciaInvalida(
                        "El emparejamiento indicado no pertenece a la fecha ni al grupo de la jornada."));
        if (emparejamiento.equipoVisitanteId() == null) {
            throw ReglaNegocioException.noProcesable("RF-037",
                    "El emparejamiento indicado es un descanso: no lleva partido.");
        }
        if (!emparejamiento.equipoLocalId().equals(peticion.equipoLocalId())
                || !emparejamiento.equipoVisitanteId().equals(peticion.equipoVisitanteId())) {
            throw referenciaInvalida("Los equipos no coinciden con el local y el visitante del emparejamiento.");
        }
        if (emparejamiento.partidoId() != null && emparejamiento.partidoEstado() != EstadoPartido.CANCELADO) {
            throw ReglaNegocioException.conflicto(ErroresTecnicos.DUPLICADO,
                    "El emparejamiento ya tiene un partido programado; ajústalo en lugar de registrar otro.");
        }
        return emparejamiento.id();
    }

    /**
     * Valida la llave de la liguilla que el alta liga al partido (B-25.2, RF-080, DEC-296) y la deja
     * bloqueada hasta el fin de la transacción.
     *
     * <ul>
     *   <li>Jornada de fase sin {@code llaveId}: {@code 422 RF-080}. Jornada de la fase regular con
     *       {@code llaveId}: {@code 422 REFERENCIA_INVALIDA}. Sin fase ni llave: {@code null}.</li>
     *   <li>La llave debe ser de la liga y de la fase de la jornada ({@code 422 REFERENCIA_INVALIDA}).</li>
     *   <li>Sin sus dos equipos ({@code 409 RF-080}: falta que avance el ganador anterior) o con ganador
     *       ({@code 409 RF-080}: ya se decidió).</li>
     *   <li>El local es el equipo A (mejor sembrado) y el visitante el B ({@code 422 RF-080}, DEC-293).</li>
     *   <li>Con un partido no cancelado, {@code 409 DUPLICADO}, como el emparejamiento; uno cancelado no
     *       cuenta y la llave se reprograma.</li>
     * </ul>
     */
    private UUID llaveProgramable(DatosJornada jornada, CrearPartidoRequest peticion) {
        if (jornada.faseId() == null) {
            if (peticion.llaveId() != null) {
                throw referenciaInvalida("La jornada es de la fase regular: sus partidos no llevan llave de liguilla.");
            }
            return null;
        }
        if (peticion.llaveId() == null) {
            throw ReglaNegocioException.noProcesable("RF-080",
                    "En la liguilla cada partido es de una llave: elígela.");
        }
        JornadaRepository.LlaveDeJornada llave = jornadas.bloquearLlave(ligaId, jornada.faseId(), peticion.llaveId())
                .orElseThrow(() -> referenciaInvalida("La llave indicada no pertenece a la fase de la jornada."));
        if (llave.equipoAId() == null || llave.equipoBId() == null) {
            throw ReglaNegocioException.conflicto("RF-080",
                    "La llave todavía no tiene sus dos equipos: se programa cuando avancen los ganadores de la "
                            + "ronda anterior.");
        }
        if (llave.ganadorId() != null) {
            throw ReglaNegocioException.conflicto("RF-080",
                    "La llave ya tiene ganador: no se programa otro partido.");
        }
        if (!llave.equipoAId().equals(peticion.equipoLocalId())
                || !llave.equipoBId().equals(peticion.equipoVisitanteId())) {
            throw ReglaNegocioException.noProcesable("RF-080",
                    "En la liguilla el local es el mejor sembrado de la llave (equipo A) y el visitante el otro "
                            + "(equipo B): usa los equipos de la llave.");
        }
        if (jornadas.llaveConPartidoActivo(llave.id())) {
            throw ReglaNegocioException.conflicto(ErroresTecnicos.DUPLICADO,
                    "La llave ya tiene un partido programado; ajústalo o cancélalo en lugar de registrar otro.");
        }
        return llave.id();
    }

    /** El equipo debe existir y pertenecer al grupo de la jornada (RF-033). */
    private EquipoDeLiga equipoDelGrupo(UUID grupoId, UUID equipoId) {
        if (equipoId == null) {
            throw invalida("Indica los dos equipos del partido.");
        }
        EquipoDeLiga equipo = jornadas.buscarEquipo(ligaId, equipoId)
                .orElseThrow(() -> referenciaInvalida("Uno de los equipos indicados no existe en la liga."));
        if (!equipo.grupoId().equals(grupoId)) {
            throw ReglaNegocioException.noProcesable("RF-033",
                    "El equipo «" + equipo.nombre() + "» no pertenece al grupo de la jornada.");
        }
        return equipo;
    }

    /**
     * Bloquea la cancha de la liga y la devuelve con su nombre y estado para VAL-005.
     *
     * @throws ReglaNegocioException 422 {@code REFERENCIA_INVALIDA} si falta o no existe en la liga
     */
    private CanchaDeLiga bloquearCancha(UUID canchaId) {
        if (canchaId == null) {
            throw referenciaInvalida("La cancha indicada no existe en la liga.");
        }
        return jornadas.bloquearCancha(ligaId, canchaId)
                .orElseThrow(() -> referenciaInvalida("La cancha indicada no existe en la liga."));
    }

    private static int numeroValido(Integer numero) {
        if (numero == null) {
            throw invalida("El número de la jornada es obligatorio.");
        }
        if (numero < 1) {
            throw invalida("El número de la jornada debe ser mayor que cero.");
        }
        return numero;
    }

    /**
     * Motivo de localía que se guarda con el partido (RF-120, VAL-027).
     *
     * <ul>
     *   <li>Sin advertencias: {@code null}; un motivo enviado se ignora porque no hay nada que aceptar.</li>
     *   <li>Con advertencias y {@code motivoAceptacion} en la petición: debe tener al menos 10
     *       caracteres, como RN-021.</li>
     *   <li>Con advertencias, sin motivo en la petición y con uno ya guardado: [PROPUESTA] se
     *       conserva, para no pedirlo otra vez en cada ajuste de horario del mismo partido.</li>
     *   <li>En otro caso: {@code 409 VAL-027} con la primera explicación y las extensiones
     *       {@code aceptable: true} y {@code advertencias} (convenciones de API §3.1).</li>
     * </ul>
     */
    private static String motivoLocalia(List<Advertencia> advertencias, String enviado, String guardado,
            UUID partidoId) {
        if (advertencias.isEmpty()) {
            return null;
        }
        String texto = enviado == null ? "" : enviado.strip();
        if (texto.isEmpty() && guardado != null) {
            return guardado;
        }
        if (texto.length() >= MINIMO_MOTIVO) {
            return texto;
        }
        List<Aviso> avisos = advertencias.stream()
                .map(advertencia -> new Aviso(partidoId, ValidadorLocalia.CODIGO, advertencia.mensaje()))
                .toList();
        throw ReglaNegocioException.conflicto(ValidadorLocalia.CODIGO,
                        advertencias.getFirst().mensaje() + " Para aceptarlo escribe un motivo de localía de al menos "
                                + MINIMO_MOTIVO + " caracteres.")
                .con("aceptable", true)
                .con("advertencias", avisos);
    }

    /** RF-093: la aceptación de una advertencia de localía, con su motivo y las reglas que no se respetan. */
    private void auditarLocalia(UUID partidoId, UUID jornadaId, List<Advertencia> advertencias, String motivoLocalia) {
        if (motivoLocalia == null) {
            return;
        }
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("jornadaId", jornadaId.toString());
        detalle.put("reglas", advertencias.stream().map(advertencia -> advertencia.regla().name()).toList());
        auditar("ACEPTAR_LOCALIA", ENTIDAD_PARTIDO, partidoId, motivoLocalia, detalle);
    }

    private static String motivoValido(String motivo) {
        String texto = motivo == null ? "" : motivo.strip();
        if (texto.length() < MINIMO_MOTIVO) {
            throw ReglaNegocioException.invalida("RN-021",
                    "Escribe un motivo de al menos " + MINIMO_MOTIVO + " caracteres para ajustar el partido.");
        }
        return texto;
    }

    private static List<String> camposCambiados(DatosPartido actual, UUID localId, UUID visitanteId,
            UUID canchaId, OffsetDateTime inicio) {
        List<String> campos = new ArrayList<>();
        if (!Objects.equals(localId, actual.equipoLocalId())) {
            campos.add("equipoLocalId");
        }
        if (!Objects.equals(visitanteId, actual.equipoVisitanteId())) {
            campos.add("equipoVisitanteId");
        }
        if (!Objects.equals(canchaId, actual.canchaId())) {
            campos.add("canchaId");
        }
        if (!Objects.equals(inicio.toInstant(), actual.inicio().toInstant())) {
            campos.add("inicio");
        }
        return campos;
    }

    // ── Representación ─────────────────────────────────────────────────────────────────────────

    private static JornadaDto aDto(DatosJornada datos, List<PartidoDto> partidos) {
        return aDto(datos, partidos, null);
    }

    private static JornadaDto aDto(DatosJornada datos, List<PartidoDto> partidos, Integer numeroFecha) {
        return new JornadaDto(datos.id(), datos.grupoId(), datos.faseId(), datos.numero(),
                datos.estadoPublicacion(), partidos, datos.enviadaPor(), datos.enviadaEn(),
                datos.aprobadaPor(), datos.aprobadaEn(), datos.publicadaEn(), datos.observaciones(),
                datos.creadoEn(), datos.actualizadoEn(), numeroFecha);
    }

    private static PartidoDto aDto(DatosPartido datos) {
        return new PartidoDto(datos.id(), datos.jornadaId(),
                new ReferenciaDto(datos.equipoLocalId(), datos.equipoLocalNombre()),
                new ReferenciaDto(datos.equipoVisitanteId(), datos.equipoVisitanteNombre()),
                new ReferenciaDto(datos.canchaId(), datos.canchaNombre()),
                datos.inicio(), datos.finBloque(), datos.estado(), datos.motivoLocalia(),
                datos.creadoEn(), datos.actualizadoEn(), datos.llaveId());
    }

    // ── Auditoría (RF-093): solo identificadores ───────────────────────────────────────────────

    private void auditar(String accion, String entidad, UUID entidadId, String motivo, Map<String, Object> detalle) {
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, accion, entidad, entidadId.toString(), motivo,
                detalle));
    }

    private static ReglaNegocioException invalida(String mensaje) {
        return ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION, mensaje);
    }

    private static ReglaNegocioException referenciaInvalida(String mensaje) {
        return ReglaNegocioException.noProcesable(ErroresTecnicos.REFERENCIA_INVALIDA, mensaje);
    }
}

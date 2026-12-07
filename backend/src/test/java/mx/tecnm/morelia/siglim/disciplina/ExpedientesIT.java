package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.ResolverExpedienteRequest.SancionRequest;
import mx.tecnm.morelia.siglim.portal.PortalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * H-27.2 contra PostgreSQL real con {@link ExpedientesService} completo: expediente manual, revisión y
 * resolución con sanciones (RF-057, RF-062, RF-063), artículo no identificado (VAL-012), inmutabilidad de la
 * resolución (RF-065, {@code tg_resoluciones_inmutable}), transiciones del trigger {@code tg_expedientes_estado}
 * y el ámbito de expedientes y sanciones (ADR-0007, VAL-024).
 */
class ExpedientesIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final ZoneId MEXICO = ZoneId.of("America/Mexico_City");
    private static final String FUNDAMENTOS = "Conducta acreditada con el informe del árbitro y la cédula.";

    @Autowired
    private ExpedientesService servicio;

    @Autowired
    private PortalService portal;

    @Autowired
    private MotivoOperacion motivoOperacion;

    @Autowired
    private PlatformTransactionManager transacciones;

    private UUID temporada;
    private UUID categoria;
    private UUID grupo;
    private UUID clubA;
    private UUID clubB;
    private UUID equipoA;
    private UUID jugador;
    private UUID comision;

    @BeforeEach
    void prepararEscenario() {
        temporada = jdbc.sql("""
                        INSERT INTO siglim.temporadas (liga_id, nombre, fecha_inicio)
                        VALUES (:liga, :nombre, DATE '2035-08-01') RETURNING id
                        """).param("liga", LIGA).param("nombre", "Temporada " + UUID.randomUUID())
                .query(UUID.class).single();
        categoria = jdbc.sql("""
                        INSERT INTO siglim.categorias (liga_id, nombre, tipo, orden)
                        SELECT :liga, :nombre, 'LIBRE', coalesce(max(orden), 0) + 1 FROM siglim.categorias RETURNING id
                        """).param("liga", LIGA).param("nombre", "Categoría " + UUID.randomUUID())
                .query(UUID.class).single();
        UUID categoriaTemporada = jdbc.sql("""
                        INSERT INTO siglim.categorias_temporada (temporada_id, categoria_id) VALUES (:t, :c) RETURNING id
                        """).param("t", temporada).param("c", categoria).query(UUID.class).single();
        grupo = jdbc.sql("INSERT INTO siglim.grupos (categoria_temporada_id, nombre) VALUES (:ct, 'A') RETURNING id")
                .param("ct", categoriaTemporada).query(UUID.class).single();
        clubA = club("Halcones");
        clubB = club("Toros");
        equipoA = jdbc.sql("INSERT INTO siglim.equipos (club_id, grupo_id, nombre) VALUES (:club, :grupo, :nombre) RETURNING id")
                .param("club", clubA).param("grupo", grupo).param("nombre", "Halcones " + UUID.randomUUID())
                .query(UUID.class).single();
        jugador = jdbc.sql("""
                        INSERT INTO siglim.personas (curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                        VALUES (:curp, 'Miguel', 'Pantoja', 'Prueba', DATE '1995-01-01') RETURNING id
                        """).param("curp", curp()).query(UUID.class).single();
        jdbc.sql("""
                        INSERT INTO siglim.registros_jugador (persona_id, equipo_id, temporada_id, alta_en)
                        VALUES (:persona, :equipo, :temporada, DATE '2035-08-15')
                        """).param("persona", jugador).param("equipo", equipoA).param("temporada", temporada).update();
        comision = perfilDeLiga("COMISION_DISCIPLINARIA");
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("H-27 criterio 2 · RF-057 · RF-062 · RF-063: abrir, revisar y resolver; la suspensión nace VIGENTE por partidos desde hoy")
    void resolverConSuspension() {
        UUID articulo = articulo("SUSPENSION_PARTIDOS", "JUGADOR", "partidos_suspension", 3);
        iniciarSesion(comision);

        ExpedienteDto abierto = servicio.abrirManual(new CrearExpedienteRequest(temporada,
                "Agresión al árbitro asistente después del partido"));
        assertThat(abierto.estado()).isEqualTo(EstadoExpediente.ABIERTO);
        assertThat(abierto.origen()).isEqualTo(OrigenExpediente.MANUAL);
        assertThat(abierto.folio()).matches("EXP-2035-\\d{4}");
        assertThat(abierto.acciones()).containsExactly(AccionExpediente.INICIAR_REVISION);

        ExpedienteDto enRevision = servicio.iniciarRevision(abierto.id());
        assertThat(enRevision.estado()).isEqualTo(EstadoExpediente.EN_REVISION);
        assertThat(enRevision.acciones()).containsExactly(AccionExpediente.RESOLVER);

        ExpedienteDto resuelto = servicio.resolver(abierto.id(), new ResolverExpedienteRequest(articulo, FUNDAMENTOS,
                false, List.of(sancionA(jugador, null, null))));

        assertThat(resuelto.estado()).isEqualTo(EstadoExpediente.RESUELTO);
        assertThat(resuelto.acciones()).isEmpty();
        assertThat(resuelto.resoluciones()).singleElement().satisfies(resolucion -> {
            assertThat(resolucion.instancia()).isEqualTo("PRIMERA");
            assertThat(resolucion.articulo().id()).isEqualTo(articulo);
            assertThat(resolucion.fundamentos()).isEqualTo(FUNDAMENTOS);
            assertThat(resolucion.sinSancion()).isFalse();
            assertThat(resolucion.sanciones()).singleElement().satisfies(sancion -> {
                assertThat(sancion.tipo()).isEqualTo(TipoSancion.SUSPENSION_PARTIDOS);
                assertThat(sancion.sujeto()).isEqualTo(SujetoSancion.JUGADOR);
                assertThat(sancion.efecto()).isEqualTo(EfectoSancion.HACIA_ADELANTE);
                assertThat(sancion.persona().id()).isEqualTo(jugador);
                assertThat(sancion.persona().nombre()).isEqualTo("Miguel Pantoja Prueba");
                assertThat(sancion.partidos()).as("RF-063: los del artículo").isEqualTo(3);
                assertThat(sancion.partidosCumplidos()).isZero();
                assertThat(sancion.vigenteDesde()).isEqualTo(LocalDate.now(MEXICO));
                assertThat(sancion.vigenteHasta()).as("por partidos, sin fecha de fin").isNull();
                assertThat(sancion.estado()).isEqualTo(EstadoSancion.VIGENTE);
                assertThat(sancion.expediente().folio()).isEqualTo(abierto.folio());
            });
        });
        assertThat(jdbc.sql("SELECT temporada_id FROM siglim.sanciones s JOIN siglim.resoluciones r ON r.id = s.resolucion_id"
                        + " WHERE r.expediente_id = :id").param("id", abierto.id()).query(UUID.class).single())
                .isEqualTo(temporada);
        assertThat(jdbc.sql("""
                        SELECT coalesce(estado_anterior::text, '-') || ' ' || estado_nuevo || ' ' || motivo
                          FROM siglim.expediente_estado_historial WHERE expediente_id = :id ORDER BY id
                        """).param("id", abierto.id()).query(String.class).list())
                .containsExactly("- ABIERTO " + ExpedientesService.MOTIVO_MANUAL,
                        "ABIERTO EN_REVISION " + ExpedientesService.MOTIVO_REVISION,
                        "EN_REVISION RESUELTO " + ExpedientesService.MOTIVO_RESOLUCION);
        assertThat(jdbc.sql("""
                        SELECT accion || ' ' || ((detalle -> 'fundamentos') IS NOT NULL)
                          FROM siglim.auditoria WHERE entidad = 'expedientes' AND entidad_id = :id
                         ORDER BY ocurrido_en, id
                        """).param("id", abierto.id().toString()).query(String.class).list())
                .containsExactly("ABRIR_EXPEDIENTE false", "INICIAR_REVISION_EXPEDIENTE false",
                        "RESOLVER_EXPEDIENTE false");
    }

    @Test
    @DisplayName("RF-063: una baja por fechas guarda su vigencia; sin sanción no se escriben sanciones")
    void vigenciaPorFechasYSinSancion() {
        UUID baja = articulo("BAJA", "JUGADOR", null, null);
        iniciarSesion(comision);
        UUID primero = enRevision();
        LocalDate desde = LocalDate.of(2035, 9, 1);
        LocalDate hasta = LocalDate.of(2035, 12, 31);

        SancionDto sancion = servicio.resolver(primero, new ResolverExpedienteRequest(baja, FUNDAMENTOS, false,
                        List.of(new SancionRequest(null, null, jugador, null, null, null, null, null, desde, hasta))))
                .resoluciones().getFirst().sanciones().getFirst();
        assertThat(sancion.vigenteDesde()).isEqualTo(desde);
        assertThat(sancion.vigenteHasta()).isEqualTo(hasta);
        assertThat(sancion.partidos()).isNull();

        UUID segundo = enRevision();
        ExpedienteDto sinSancion = servicio.resolver(segundo, new ResolverExpedienteRequest(null,
                "No se acreditó la conducta reportada.", true, List.of()));
        assertThat(sinSancion.estado()).isEqualTo(EstadoExpediente.RESUELTO);
        assertThat(sinSancion.resoluciones()).singleElement().satisfies(resolucion -> {
            assertThat(resolucion.sinSancion()).isTrue();
            assertThat(resolucion.articulo()).isNull();
            assertThat(resolucion.sanciones()).isEmpty();
        });
    }

    @Test
    @DisplayName("H-27 criterio 5 · VAL-012: sin artículo identificado responde 422 y el expediente sigue en revisión")
    void sinArticuloQuedaEnRevision() {
        iniciarSesion(comision);
        UUID expediente = enRevision();

        esperarError(() -> servicio.resolver(expediente, new ResolverExpedienteRequest(null, FUNDAMENTOS, false,
                List.of(sancionA(jugador, null, null)))), "VAL-012", HttpStatus.UNPROCESSABLE_CONTENT);

        assertThat(servicio.consultar(expediente).estado()).isEqualTo(EstadoExpediente.EN_REVISION);
        assertThat(resoluciones(expediente)).isZero();
    }

    @Test
    @DisplayName("H-27 criterio 4 · RF-065: la resolución no se modifica, no se borra ni se emite otra")
    void resolucionInmutable() {
        UUID articulo = articulo("SUSPENSION_PARTIDOS", "JUGADOR", "partidos_suspension", 2);
        iniciarSesion(comision);
        UUID expediente = enRevision();
        servicio.resolver(expediente, new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(sancionA(jugador, null, null))));

        esperarError(() -> servicio.resolver(expediente, new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(sancionA(jugador, null, null)))), "RF-062", HttpStatus.CONFLICT);
        esperarError(() -> servicio.iniciarRevision(expediente), "RF-062", HttpStatus.CONFLICT);
        assertThatThrownBy(() -> jdbc.sql("UPDATE siglim.resoluciones SET fundamentos = 'Otro' WHERE expediente_id = :id")
                .param("id", expediente).update()).hasMessageContaining("RNF-015");
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM siglim.resoluciones WHERE expediente_id = :id")
                .param("id", expediente).update()).hasMessageContaining("RNF-015");
        assertThat(resoluciones(expediente)).isEqualTo(1);
        assertThat(jdbc.sql("SELECT fundamentos FROM siglim.resoluciones WHERE expediente_id = :id")
                .param("id", expediente).query(String.class).single()).isEqualTo(FUNDAMENTOS);
    }

    @Test
    @DisplayName("RF-062: resolver un expediente abierto sin revisión responde 409 y el trigger repite la regla")
    void resolverSinRevision() {
        UUID articulo = articulo("SUSPENSION_PARTIDOS", "JUGADOR", "partidos_suspension", 1);
        iniciarSesion(comision);
        UUID expediente = servicio.abrirManual(new CrearExpedienteRequest(temporada, "Protesta formal del club")).id();

        esperarError(() -> servicio.resolver(expediente, new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(sancionA(jugador, null, null)))), "RF-062", HttpStatus.CONFLICT);
        assertThatThrownBy(() -> jdbc.sql("UPDATE siglim.expedientes SET estado = 'RESUELTO' WHERE id = :id")
                .param("id", expediente).update()).hasMessageContaining("RF-062");
    }

    @Test
    @DisplayName("VAL-013: una sanción distinta de la del artículo o con valores que no aplican responde 422")
    void sancionFueraDelCatalogo() {
        UUID articulo = articulo("SUSPENSION_PARTIDOS", "JUGADOR", "partidos_suspension", 2);
        iniciarSesion(comision);
        UUID expediente = enRevision();

        esperarError(() -> servicio.resolver(expediente, new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(new SancionRequest(TipoSancion.MULTA, null, jugador, null, null, null, null, null, null, null)))),
                "VAL-013", HttpStatus.UNPROCESSABLE_CONTENT);
        esperarError(() -> servicio.resolver(expediente, new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(new SancionRequest(null, null, null, equipoA, null, null, null, null, null, null)))),
                "VAL-013", HttpStatus.UNPROCESSABLE_CONTENT);
        esperarError(() -> servicio.resolver(expediente, new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(new SancionRequest(null, null, jugador, null, null, null, 5, null, null, null)))),
                "VAL-013", HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(resoluciones(expediente)).isZero();
    }

    @Test
    @DisplayName("ADR-0007 · VAL-024: la directiva del club del jugador y el jugador ven la sanción; otro club no ve nada")
    void ambitoDeExpedientesYSanciones() {
        UUID articulo = articulo("SUSPENSION_PARTIDOS", "JUGADOR", "partidos_suspension", 2);
        iniciarSesion(comision);
        UUID expediente = enRevision();
        UUID sancion = servicio.resolver(expediente, new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(sancionA(jugador, null, null)))).resoluciones().getFirst().sanciones().getFirst().id();
        assertThat(servicio.listar(new FiltroExpedientes(EstadoExpediente.RESUELTO, temporada, 0, 20)).contenido())
                .extracting(ExpedienteResumenDto::id).containsExactly(expediente);

        iniciarSesion(perfilDeClub(clubA));
        assertThat(servicio.listarSanciones(new FiltroSanciones(true, null, temporada, 0, 20)).contenido())
                .extracting(SancionDto::id).containsExactly(sancion);
        assertThat(servicio.consultar(expediente).id()).isEqualTo(expediente);

        iniciarSesion(perfilDeClub(clubB));
        assertThat(servicio.listarSanciones(new FiltroSanciones(null, null, temporada, 0, 20)).totalElementos()).isZero();
        assertThat(servicio.listar(new FiltroExpedientes(null, temporada, 0, 20)).totalElementos()).isZero();
        assertThatThrownBy(() -> servicio.consultar(expediente)).isInstanceOf(RecursoNoEncontradoException.class);

        iniciarSesion(perfilDelJugador());
        assertThat(servicio.listarSanciones(new FiltroSanciones(true, SujetoSancion.JUGADOR, temporada, 0, 20)).contenido())
                .extracting(SancionDto::id).containsExactly(sancion);
        assertThat(servicio.consultar(expediente).acciones()).as("sin RESOLVER no hay acciones").isEmpty();
        esperarError(() -> servicio.iniciarRevision(expediente), "VAL-015", HttpStatus.FORBIDDEN);
    }

    // ── Publicación de sanciones y lista de castigados (B-20.1) ─────────────────────────────────

    @Test
    @DisplayName("RF-068 · DEC-288: la Comisión publica una sanción vigente; llega a v_publica_sanciones y al portal, y se audita")
    void publicarSancionVigente() {
        UUID articulo = articulo("SUSPENSION_PARTIDOS", "JUGADOR", "partidos_suspension", 2);
        iniciarSesion(comision);
        UUID sancion = resolverCon(articulo, sancionA(jugador, null, null));
        assertThat(soloSancion().acciones()).containsExactly(AccionSancion.PUBLICAR);
        assertThat(publicadas(sancion)).as("sin publicar no está en la vista").isZero();

        SancionDto publicada = servicio.publicarSancion(sancion);

        assertThat(publicada.id()).isEqualTo(sancion);
        assertThat(publicada.publicadaEn()).isNotNull();
        assertThat(publicada.acciones()).isEmpty();
        assertThat(publicada.contexto().equipo().id()).isEqualTo(equipoA);
        assertThat(publicadas(sancion)).isEqualTo(1);
        assertThat(jdbc.sql("SELECT publicable FROM siglim.sanciones WHERE id = :id").param("id", sancion)
                .query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("""
                        SELECT a.accion || ' ' || a.motivo || ' ' ||
                               (SELECT string_agg(k, ',' ORDER BY k) FROM jsonb_object_keys(a.detalle) k)
                          FROM siglim.auditoria a WHERE a.entidad = 'sanciones' AND a.entidad_id = :id
                        """).param("id", sancion.toString()).query(String.class).list())
                .containsExactly("PUBLICAR_SANCION " + ExpedientesService.MOTIVO_PUBLICACION
                        + " folio,sujeto,temporadaId,tipo");

        SecurityContextHolder.clearContext();
        assertThat(portal.sanciones(categoria, null)).singleElement().satisfies(publica -> {
            assertThat(publica.id()).isEqualTo(sancion);
            assertThat(publica.equipo().id()).isEqualTo(equipoA);
        });
    }

    @Test
    @DisplayName("RF-068: publicar dos veces o una sanción CUMPLIDA responde 409 RF-068; la Directiva recibe 403 VAL-015")
    void publicarSancionErrores() {
        UUID articulo = articulo("SUSPENSION_PARTIDOS", "JUGADOR", "partidos_suspension", 2);
        iniciarSesion(comision);
        UUID vigente = resolverCon(articulo, sancionA(jugador, null, null));
        UUID cumplida = resolverCon(articulo, sancionA(jugador, null, null));
        jdbc.sql("UPDATE siglim.sanciones SET estado = 'CUMPLIDA' WHERE id = :id").param("id", cumplida).update();

        iniciarSesion(perfilDeClub(clubA));
        esperarError(() -> servicio.publicarSancion(vigente), "VAL-015", HttpStatus.FORBIDDEN);

        iniciarSesion(comision);
        servicio.publicarSancion(vigente);
        esperarError(() -> servicio.publicarSancion(vigente), "RF-068", HttpStatus.CONFLICT);
        esperarError(() -> servicio.publicarSancion(cumplida), "RF-068", HttpStatus.CONFLICT);
        assertThatThrownBy(() -> servicio.publicarSancion(UUID.randomUUID()))
                .isInstanceOf(RecursoNoEncontradoException.class);
        assertThat(jdbc.sql("SELECT publicada_en IS NULL FROM siglim.sanciones WHERE id = :id").param("id", cumplida)
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    @DisplayName("RF-066 · DEC-288: contexto de jugador (registro vigente), equipo y club, y filtros publicada, categoriaId y clubId")
    void contextoYFiltrosDeCastigados() {
        UUID categoriaOtra = jdbc.sql("""
                        INSERT INTO siglim.categorias (liga_id, nombre, tipo, orden)
                        SELECT :liga, :nombre, 'LIBRE', coalesce(max(orden), 0) + 1 FROM siglim.categorias RETURNING id
                        """).param("liga", LIGA).param("nombre", "Categoría " + UUID.randomUUID())
                .query(UUID.class).single();
        UUID categoriaTemporadaOtra = jdbc.sql("""
                        INSERT INTO siglim.categorias_temporada (temporada_id, categoria_id) VALUES (:t, :c) RETURNING id
                        """).param("t", temporada).param("c", categoriaOtra).query(UUID.class).single();
        UUID grupoOtro = jdbc.sql("INSERT INTO siglim.grupos (categoria_temporada_id, nombre) VALUES (:ct, 'B') RETURNING id")
                .param("ct", categoriaTemporadaOtra).query(UUID.class).single();
        // Otro jugador con dos registros en la temporada: uno en otra categoría, con el alta más reciente pero
        // rechazado, y el vigente en equipoA. Manda el vigente, no el más reciente (DEC-278).
        UUID castigado = jdbc.sql("""
                        INSERT INTO siglim.personas (curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                        VALUES (:curp, 'Raúl', 'Castañeda', 'Prueba', DATE '1994-01-01') RETURNING id
                        """).param("curp", curp()).query(UUID.class).single();
        UUID equipoBaja = equipo(clubA, grupoOtro);
        UUID registroBaja = jdbc.sql("""
                        INSERT INTO siglim.registros_jugador (persona_id, equipo_id, temporada_id, alta_en)
                        VALUES (:persona, :equipo, :temporada, DATE '2035-08-25') RETURNING id
                        """).param("persona", castigado).param("equipo", equipoBaja).param("temporada", temporada)
                .query(UUID.class).single();
        iniciarSesion(comision);
        new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
            motivoOperacion.fijar("Registro rechazado para la prueba de castigados");
            jdbc.sql("UPDATE siglim.registros_jugador SET estado = 'RECHAZADO' WHERE id = :id")
                    .param("id", registroBaja).update();
        });
        jdbc.sql("""
                        INSERT INTO siglim.registros_jugador (persona_id, equipo_id, temporada_id, alta_en)
                        VALUES (:persona, :equipo, :temporada, DATE '2035-08-15')
                        """).param("persona", castigado).param("equipo", equipoA).param("temporada", temporada).update();
        UUID equipoB = equipo(clubB, grupo);
        UUID suspension = articulo("SUSPENSION_PARTIDOS", "JUGADOR", "partidos_suspension", 2);
        UUID puntos = articulo("PERDIDA_PUNTOS", "EQUIPO", "puntos", 3);
        UUID multa = articulo("MULTA", "CLUB", "monto_multa", 500);
        iniciarSesion(comision);
        UUID deJugador = resolverCon(suspension, sancionA(castigado, null, null));
        UUID deEquipo = resolverCon(puntos, sancionA(null, equipoB, null));
        UUID deClub = resolverCon(multa, sancionA(null, null, clubB));
        servicio.publicarSancion(deJugador);

        List<SancionDto> todas = castigados(null, null, null);
        assertThat(todas).extracting(SancionDto::id).containsExactlyInAnyOrder(deJugador, deEquipo, deClub);
        assertThat(todas).filteredOn(s -> s.id().equals(deJugador)).singleElement().satisfies(s -> {
            assertThat(s.contexto().equipo().id()).as("registro vigente, no el más reciente").isEqualTo(equipoA);
            assertThat(s.contexto().club().id()).isEqualTo(clubA);
            assertThat(s.contexto().categoria().id()).isEqualTo(categoria);
        });
        assertThat(todas).filteredOn(s -> s.id().equals(deEquipo)).singleElement().satisfies(s -> {
            assertThat(s.contexto().equipo().id()).isEqualTo(equipoB);
            assertThat(s.contexto().club().id()).isEqualTo(clubB);
            assertThat(s.contexto().categoria().id()).isEqualTo(categoria);
        });
        assertThat(todas).filteredOn(s -> s.id().equals(deClub)).singleElement().satisfies(s -> {
            assertThat(s.contexto().equipo()).isNull();
            assertThat(s.contexto().club().id()).isEqualTo(clubB);
            assertThat(s.contexto().categoria()).isNull();
        });

        assertThat(castigados(true, null, null)).extracting(SancionDto::id).containsExactly(deJugador);
        assertThat(castigados(false, null, null)).extracting(SancionDto::id).containsExactlyInAnyOrder(deEquipo, deClub);
        assertThat(castigados(null, categoria, null)).extracting(SancionDto::id)
                .containsExactlyInAnyOrder(deJugador, deEquipo);
        assertThat(castigados(null, categoriaOtra, null)).isEmpty();
        assertThat(castigados(null, null, clubA)).extracting(SancionDto::id).containsExactly(deJugador);
        assertThat(castigados(null, null, clubB)).extracting(SancionDto::id).containsExactlyInAnyOrder(deEquipo, deClub);
        assertThat(servicio.listarSanciones(new FiltroSanciones(true, null, temporada, false, categoria, clubB, 0, 20))
                .totalElementos()).as("el total usa la misma condición").isEqualTo(1);
    }

    @Test
    @DisplayName("RF-068: PUBLICAR aparece para la Comisión y no para el Presidente (CONSULTAR sin PUBLICAR), también en el detalle")
    void accionesSegunElPermiso() {
        UUID articulo = articulo("SUSPENSION_PARTIDOS", "JUGADOR", "partidos_suspension", 2);
        iniciarSesion(comision);
        UUID expediente = enRevision();
        servicio.resolver(expediente, new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(sancionA(jugador, null, null))));
        assertThat(soloSancion().acciones()).containsExactly(AccionSancion.PUBLICAR);
        assertThat(servicio.consultar(expediente).resoluciones().getFirst().sanciones().getFirst().acciones())
                .containsExactly(AccionSancion.PUBLICAR);

        iniciarSesion(perfilDeLiga("PRESIDENTE"));
        UUID sancion = soloSancion().id();
        assertThat(soloSancion().acciones()).isEmpty();
        assertThat(servicio.consultar(expediente).resoluciones().getFirst().sanciones().getFirst().acciones()).isEmpty();
        esperarError(() -> servicio.publicarSancion(sancion), "VAL-015", HttpStatus.FORBIDDEN);
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    /** Expediente manual resuelto con una sanción; devuelve el id de la sanción. */
    private UUID resolverCon(UUID articulo, SancionRequest sancion) {
        return servicio.resolver(enRevision(), new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(sancion))).resoluciones().getFirst().sanciones().getFirst().id();
    }

    private SancionDto soloSancion() {
        List<SancionDto> sanciones = castigados(null, null, null);
        assertThat(sanciones).hasSize(1);
        return sanciones.getFirst();
    }

    private List<SancionDto> castigados(Boolean publicada, UUID categoriaId, UUID clubId) {
        return servicio.listarSanciones(new FiltroSanciones(true, null, temporada, publicada, categoriaId, clubId, 0, 20))
                .contenido();
    }

    private int publicadas(UUID sancion) {
        return jdbc.sql("SELECT count(*) FROM siglim.v_publica_sanciones WHERE sancion_id = :id")
                .param("id", sancion).query(Integer.class).single();
    }

    private UUID equipo(UUID club, UUID grupoDelEquipo) {
        return jdbc.sql("INSERT INTO siglim.equipos (club_id, grupo_id, nombre) VALUES (:club, :grupo, :nombre) RETURNING id")
                .param("club", club).param("grupo", grupoDelEquipo).param("nombre", "Equipo " + UUID.randomUUID())
                .query(UUID.class).single();
    }

    private UUID enRevision() {
        UUID id = servicio.abrirManual(new CrearExpedienteRequest(temporada, "Hechos reportados por el árbitro")).id();
        servicio.iniciarRevision(id);
        return id;
    }

    private static SancionRequest sancionA(UUID persona, UUID equipo, UUID club) {
        return new SancionRequest(null, null, persona, equipo, club, null, null, null, null, null);
    }

    private UUID articulo(String tipo, String sujeto, String columnaValor, Integer valor) {
        String columnas = columnaValor == null ? "" : ", " + columnaValor;
        String valores = columnaValor == null ? "" : ", :valor";
        var sentencia = jdbc.sql("INSERT INTO siglim.articulos (liga_id, numero, descripcion, tipo_sancion, sujeto" + columnas
                        + ") VALUES (:liga, :numero, 'Artículo de prueba', CAST(:tipo AS siglim.tipo_sancion),"
                        + " CAST(:sujeto AS siglim.sujeto_sancion)" + valores + ") RETURNING id")
                .param("liga", LIGA).param("numero", "P-" + ThreadLocalRandom.current().nextInt(1_000_000))
                .param("tipo", tipo).param("sujeto", sujeto);
        if (columnaValor != null) {
            sentencia = sentencia.param("valor", valor);
        }
        return sentencia.query(UUID.class).single();
    }

    private int resoluciones(UUID expediente) {
        return jdbc.sql("SELECT count(*) FROM siglim.resoluciones WHERE expediente_id = :id")
                .param("id", expediente).query(Integer.class).single();
    }

    private UUID club(String nombre) {
        return jdbc.sql("INSERT INTO siglim.clubes (liga_id, nombre) VALUES (:liga, :nombre) RETURNING id")
                .param("liga", LIGA).param("nombre", "Club " + nombre + " " + UUID.randomUUID())
                .query(UUID.class).single();
    }

    private UUID perfilDeLiga(String codigoRol) {
        UUID perfil = perfil(null);
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'LIGA' FROM siglim.roles r WHERE r.codigo = :rol
                        """).param("perfil", perfil).param("rol", codigoRol).update();
        return perfil;
    }

    private UUID perfilDeClub(UUID club) {
        UUID perfil = perfil(null);
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito, club_id)
                        SELECT :perfil, r.id, r.liga_id, 'CLUB', :club FROM siglim.roles r WHERE r.codigo = 'DIRECTIVA_CLUB'
                        """).param("perfil", perfil).param("club", club).update();
        return perfil;
    }

    private UUID perfilDelJugador() {
        UUID perfil = perfil(jugador);
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'PROPIO' FROM siglim.roles r WHERE r.codigo = 'JUGADOR_TUTOR'
                        """).param("perfil", perfil).update();
        return perfil;
    }

    private UUID perfil(UUID persona) {
        UUID usuarioAuth = UUID.randomUUID();
        jdbc.sql("INSERT INTO auth.users (id, email, aud, role) VALUES (:id, :correo, 'authenticated', 'authenticated')")
                .param("id", usuarioAuth).param("correo", usuarioAuth + "@prueba.mx").update();
        return jdbc.sql("""
                        INSERT INTO siglim.perfiles (usuario_auth_id, persona_id, nombre_mostrado, correo)
                        VALUES (:usuario, :persona, 'Perfil de prueba', :correo) RETURNING id
                        """)
                .param("usuario", usuarioAuth).param("persona", persona).param("correo", usuarioAuth + "@prueba.mx")
                .query(UUID.class).single();
    }

    private static String curp() {
        return "XEXP" + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000))
                + "HMNXXX" + String.format("%02d", ThreadLocalRandom.current().nextInt(100));
    }

    private static void iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
    }

    private static void esperarError(Runnable accion, String codigo, HttpStatus estado) {
        assertThatThrownBy(accion::run).isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
            assertThat(error.codigo()).isEqualTo(codigo);
            assertThat(error.estado()).isEqualTo(estado);
        });
    }
}

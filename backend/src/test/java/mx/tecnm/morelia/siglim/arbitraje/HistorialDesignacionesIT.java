package mx.tecnm.morelia.siglim.arbitraje;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.PartidosPrueba;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.programacion.EstadoJornada;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import tools.jackson.databind.json.JsonMapper;

/**
 * B-10.1 contra PostgreSQL real, con {@link DesignacionService} completo: el historial de
 * designaciones por árbitro y por partido con la matriz de permisos de la migración, el ámbito
 * ({@code LIGA} de la Comisión y {@code PROPIO} del árbitro con {@code es_titular}), las jornadas
 * publicadas, los filtros y el conteo.
 *
 * <p>Refs: B-10.1, RF-024, RN-005, VAL-024, DEC-78, DEC-260, DEC-261, DEC-262
 */
class HistorialDesignacionesIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final OffsetDateTime INICIO = OffsetDateTime.parse("2033-03-05T10:00:00-06:00");
    private static final String MOTIVO = "El árbitro central se lesionó en el calentamiento";
    private static final String MOTIVO_RETIRO = "El asistente avisó que no puede asistir";

    @Autowired
    private DesignacionService servicio;

    @Autowired
    private JsonMapper json;

    /** Datos creados por la prueba; se retiran para no contaminar a las demás clases *IT. */
    private final List<UUID> arbitrosCreados = new ArrayList<>();
    private final List<UUID> clubesCreados = new ArrayList<>();
    private final List<String> curps = new ArrayList<>();

    @AfterEach
    void limpiarDatosCreados() {
        SecurityContextHolder.clearContext();
        for (UUID arbitro : arbitrosCreados) {
            jdbc.sql("DELETE FROM siglim.designaciones WHERE arbitro_id = :id").param("id", arbitro).update();
            jdbc.sql("DELETE FROM siglim.arbitros WHERE id = :id").param("id", arbitro).update();
        }
        for (UUID club : clubesCreados) {
            jdbc.sql("DELETE FROM siglim.clubes WHERE id = :id").param("id", club).update();
        }
        arbitrosCreados.clear();
        clubesCreados.clear();
        curps.clear();
    }

    @Test
    @DisplayName("B-10.1 · DEC-262: sustituir al central deja dos filas en el historial del partido, la anterior sin vigencia y con motivo")
    void sustitucionDelCentral() {
        UUID partido = partido(INICIO);
        UUID club = club();
        UUID primero = arbitro(club, persona());
        UUID segundo = arbitro(club, persona());
        iniciarSesion(perfilConRol("COMISION_ARBITRAJE"));
        DesignacionDto anterior = servicio.designar(partido, central(primero));
        DesignacionDto nueva = servicio.designar(partido,
                new DesignarArbitroRequest(segundo, FuncionArbitral.CENTRAL, MOTIVO));

        Pagina<HistorialDesignacionDto> pagina = servicio.historialPorPartido(partido, filtro(null));

        assertThat(pagina.totalElementos()).isEqualTo(2);
        assertThat(pagina.contenido()).extracting(HistorialDesignacionDto::id)
                .as("de la más reciente a la más antigua").containsExactly(nueva.id(), anterior.id());
        HistorialDesignacionDto vigente = pagina.contenido().get(0);
        assertThat(vigente.vigente()).isTrue();
        assertThat(vigente.motivoCambio()).isNull();
        assertThat(vigente.arbitro().id()).isEqualTo(segundo);
        assertThat(vigente.arbitro().club().id()).isEqualTo(club);
        assertThat(vigente.partido().id()).isEqualTo(partido);
        assertThat(vigente.partido().inicio().toInstant()).isEqualTo(INICIO.toInstant());
        assertThat(vigente.partido().inicio().getOffset().getTotalSeconds()).as("America/Mexico_City")
                .isEqualTo(-6 * 3600);
        assertThat(vigente.partido().jornada().numero()).isEqualTo(1);
        HistorialDesignacionDto sustituida = pagina.contenido().get(1);
        assertThat(sustituida.vigente()).isFalse();
        assertThat(sustituida.motivoCambio()).isEqualTo(MOTIVO);
        assertThat(sustituida.funcion()).isEqualTo(FuncionArbitral.CENTRAL);
        assertThat(sustituida.arbitro().id()).isEqualTo(primero);
    }

    @Test
    @DisplayName("B-10.1 · RN-005: retirar un asistente aparece en el historial sin vigencia y con su motivo")
    void retiroDeAsistente() {
        UUID partido = partido(INICIO.plusDays(1));
        UUID arbitro = arbitro(club(), persona());
        iniciarSesion(perfilConRol("COMISION_ARBITRAJE"));
        DesignacionDto designada = servicio.designar(partido,
                new DesignarArbitroRequest(arbitro, FuncionArbitral.ASISTENTE, null));
        servicio.retirar(designada.id(), new RetirarDesignacionRequest(MOTIVO_RETIRO));

        Pagina<HistorialDesignacionDto> pagina = servicio.historialPorArbitro(arbitro, filtro(null));

        assertThat(pagina.contenido()).singleElement().satisfies(fila -> {
            assertThat(fila.id()).isEqualTo(designada.id());
            assertThat(fila.funcion()).isEqualTo(FuncionArbitral.ASISTENTE);
            assertThat(fila.vigente()).isFalse();
            assertThat(fila.automatica()).isFalse();
            assertThat(fila.motivoCambio()).isEqualTo(MOTIVO_RETIRO);
        });
    }

    @Test
    @DisplayName("B-10.1 · DEC-261: la Comisión (LIGA) ve también jornadas en borrador y partidos CANCELADO")
    void comisionVeBorradorYCancelado() {
        UUID enBorrador = partido(INICIO.plusDays(2));
        UUID cancelado = partido(INICIO.plusDays(3));
        UUID arbitro = arbitro(club(), persona());
        iniciarSesion(perfilConRol("COMISION_ARBITRAJE"));
        servicio.designar(enBorrador, central(arbitro));
        servicio.designar(cancelado, central(arbitro));
        cancelar(cancelado);

        Pagina<HistorialDesignacionDto> porArbitro = servicio.historialPorArbitro(arbitro, filtro(null));

        assertThat(porArbitro.totalElementos()).isEqualTo(2);
        assertThat(porArbitro.contenido()).extracting(fila -> fila.partido().id())
                .containsExactlyInAnyOrder(enBorrador, cancelado);
        assertThat(porArbitro.contenido()).allSatisfy(fila ->
                assertThat(fila.partido().jornada().estadoPublicacion()).isEqualTo(EstadoJornada.BORRADOR));
        assertThat(servicio.historialPorPartido(cancelado, filtro(null)).contenido()).singleElement()
                .satisfies(fila -> assertThat(fila.partido().estado()).isEqualTo(EstadoPartido.CANCELADO));
        UUID sinDesignaciones = partido(INICIO.plusDays(4));
        assertThat(servicio.historialPorPartido(sinDesignaciones, filtro(null)).totalElementos())
                .as("con ámbito de liga, un partido sin designaciones es una página vacía").isZero();
    }

    @Test
    @DisplayName("B-10.1 · DEC-261: el árbitro (PROPIO) ve solo las suyas en jornadas PUBLICADO y recibe 404 con las de otros")
    void arbitroVeSoloLasSuyasPublicadas() {
        UUID persona = persona();
        UUID club = club();
        UUID propio = arbitro(club, persona);
        UUID otro = arbitro(club, persona());
        UUID publicado = partido(INICIO.plusDays(5));
        UUID enBorrador = partido(INICIO.plusDays(6));
        UUID ajeno = partido(INICIO.plusDays(7));
        publicarJornadaDe(publicado);
        publicarJornadaDe(ajeno);
        iniciarSesion(perfilConRol("COMISION_ARBITRAJE"));
        DesignacionDto suya = servicio.designar(publicado, central(propio));
        servicio.designar(publicado, new DesignarArbitroRequest(otro, FuncionArbitral.ASISTENTE, null));
        servicio.designar(enBorrador, central(propio));
        servicio.designar(ajeno, central(otro));

        iniciarSesion(perfilConRolYPersona("ARBITRO", persona));

        Pagina<HistorialDesignacionDto> propias = servicio.historialPorArbitro(propio, filtro(null));
        assertThat(propias.totalElementos()).isEqualTo(1);
        assertThat(propias.contenido()).singleElement().satisfies(fila -> {
            assertThat(fila.id()).isEqualTo(suya.id());
            assertThat(fila.partido().jornada().estadoPublicacion()).isEqualTo(EstadoJornada.PUBLICADO);
        });
        assertThat(servicio.historialPorPartido(publicado, filtro(null)).contenido())
                .as("del partido publicado solo ve su designación, no la del otro asistente")
                .extracting(HistorialDesignacionDto::id).containsExactly(suya.id());

        assertThatThrownBy(() -> servicio.historialPorArbitro(otro, filtro(null)))
                .as("árbitro de otro").isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.historialPorPartido(ajeno, filtro(null)))
                .as("partido donde nunca lo designaron").isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.historialPorPartido(enBorrador, filtro(null)))
                .as("jornada aún no publicada").isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.historialPorPartido(UUID.randomUUID(), filtro(null)))
                .as("partido inexistente").isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("B-10.1 · DEC-262: vigente=false y desde/hasta filtran y el total coincide con lo listado")
    void filtrosYTotal() {
        UUID arbitro = arbitro(club(), persona());
        UUID temprano = partido(INICIO.plusDays(10));
        UUID tardio = partido(INICIO.plusDays(20));
        iniciarSesion(perfilConRol("COMISION_ARBITRAJE"));
        servicio.designar(temprano, central(arbitro));
        DesignacionDto retirada = servicio.designar(tardio, central(arbitro));
        servicio.retirar(retirada.id(), new RetirarDesignacionRequest(MOTIVO_RETIRO));

        Pagina<HistorialDesignacionDto> sinVigencia = servicio.historialPorArbitro(arbitro, filtro(false));
        assertThat(sinVigencia.contenido()).extracting(HistorialDesignacionDto::id).containsExactly(retirada.id());
        assertThat(sinVigencia.totalElementos()).isEqualTo(1);

        Pagina<HistorialDesignacionDto> vigentes = servicio.historialPorArbitro(arbitro, filtro(true));
        assertThat(vigentes.contenido()).singleElement()
                .satisfies(fila -> assertThat(fila.partido().id()).isEqualTo(temprano));
        assertThat(vigentes.totalElementos()).isEqualTo(1);

        Pagina<HistorialDesignacionDto> enRango = servicio.historialPorArbitro(arbitro,
                new FiltroHistorialDesignaciones(null, INICIO.plusDays(20), INICIO.plusDays(21), 0, 20));
        assertThat(enRango.contenido()).extracting(fila -> fila.partido().id()).containsExactly(tardio);
        assertThat(enRango.totalElementos()).isEqualTo(1);
        assertThat(servicio.historialPorArbitro(arbitro,
                new FiltroHistorialDesignaciones(null, INICIO.plusDays(11), INICIO.plusDays(20), 0, 20)).totalElementos())
                .as("[desde, hasta) excluye el partido que empieza en hasta").isZero();

        Pagina<HistorialDesignacionDto> primera = servicio.historialPorArbitro(arbitro,
                new FiltroHistorialDesignaciones(null, null, null, 0, 1));
        assertThat(primera.contenido()).hasSize(1);
        assertThat(primera.totalElementos()).isEqualTo(2);
        assertThat(primera.totalPaginas()).isEqualTo(2);
    }

    @Test
    @DisplayName("B-10.1 · DEC-78: ninguna respuesta del historial trae CURP ni quién designó")
    void sinCurp() {
        UUID persona = persona();
        UUID arbitro = arbitro(club(), persona);
        UUID partido = partido(INICIO.plusDays(30));
        publicarJornadaDe(partido);
        iniciarSesion(perfilConRol("COMISION_ARBITRAJE"));
        servicio.designar(partido, central(arbitro));

        List<Pagina<HistorialDesignacionDto>> respuestas = new ArrayList<>();
        respuestas.add(servicio.historialPorArbitro(arbitro, filtro(null)));
        respuestas.add(servicio.historialPorPartido(partido, filtro(null)));
        iniciarSesion(perfilConRolYPersona("ARBITRO", persona));
        respuestas.add(servicio.historialPorArbitro(arbitro, filtro(null)));
        respuestas.add(servicio.historialPorPartido(partido, filtro(null)));

        for (Pagina<HistorialDesignacionDto> respuesta : respuestas) {
            assertThat(respuesta.contenido()).hasSize(1);
            String texto = json.writeValueAsString(respuesta);
            assertThat(texto).doesNotContainIgnoringCase("curp").doesNotContain("designadoPor");
            assertThat(texto).doesNotContain(curps.toArray(String[]::new));
        }
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private static FiltroHistorialDesignaciones filtro(Boolean vigente) {
        return new FiltroHistorialDesignaciones(vigente, null, null, 0, 20);
    }

    private static DesignarArbitroRequest central(UUID arbitro) {
        return new DesignarArbitroRequest(arbitro, FuncionArbitral.CENTRAL, null);
    }

    private UUID partido(OffsetDateTime inicio) {
        UUID cancha = jdbc.sql("""
                        INSERT INTO siglim.canchas (liga_id, nombre, ubicacion, propietario)
                        VALUES (:liga, :nombre, 'UNIDAD_DEPORTIVA', 'LIGA') RETURNING id
                        """)
                .param("liga", LIGA).param("nombre", "Cancha " + UUID.randomUUID())
                .query(UUID.class).single();
        return new PartidosPrueba(jdbc).programar(cancha, inicio);
    }

    /** Como «Regenerar» (DEC-181): el partido se cancela con motivo, no se borra. */
    private void cancelar(UUID partido) {
        jdbc.sql("""
                        WITH motivo AS (SELECT set_config('siglim.motivo', 'Cancelado en la prueba del historial', true))
                        UPDATE siglim.partidos SET estado = 'CANCELADO'
                         WHERE id = :id AND EXISTS (SELECT 1 FROM motivo)
                        """)
                .param("id", partido).update();
    }

    /** Envía y aprueba la jornada del partido con dos perfiles distintos (RF-121). */
    private void publicarJornadaDe(UUID partido) {
        UUID jornada = jdbc.sql("SELECT jornada_id FROM siglim.partidos WHERE id = :id")
                .param("id", partido).query(UUID.class).single();
        jdbc.sql("""
                        UPDATE siglim.jornadas SET estado_publicacion = 'REVISION', enviada_por = :perfil,
                                                   enviada_en = now()
                         WHERE id = :id
                        """).param("perfil", crearPerfil()).param("id", jornada).update();
        jdbc.sql("""
                        UPDATE siglim.jornadas SET estado_publicacion = 'PUBLICADO', aprobada_por = :perfil,
                                                   aprobada_en = now()
                         WHERE id = :id
                        """).param("perfil", crearPerfil()).param("id", jornada).update();
    }

    private UUID arbitro(UUID club, UUID persona) {
        UUID id = jdbc.sql("""
                        INSERT INTO siglim.arbitros (persona_id, club_id, estado)
                        VALUES (:persona, :club, 'VALIDADO')
                        RETURNING id
                        """)
                .param("persona", persona)
                .param("club", club)
                .query(UUID.class)
                .single();
        arbitrosCreados.add(id);
        return id;
    }

    private UUID club() {
        UUID id = jdbc.sql("INSERT INTO siglim.clubes (liga_id, nombre) VALUES (:liga, :nombre) RETURNING id")
                .param("liga", LIGA)
                .param("nombre", "Árbitros historial " + UUID.randomUUID())
                .query(UUID.class)
                .single();
        clubesCreados.add(id);
        return id;
    }

    /** Persona con una CURP válida y única; se guarda para comprobar que no sale en las respuestas. */
    private UUID persona() {
        String sufijo = "" + letra() + letra() + letra() + letra();
        String curp = "HIDA850505HMN" + sufijo.substring(0, 3) + sufijo.charAt(3) + "7";
        curps.add(curp);
        return jdbc.sql("""
                        INSERT INTO siglim.personas (curp, nombre, apellido_paterno, fecha_nacimiento)
                        VALUES (:curp, 'Hilario', 'Historial', :nacimiento)
                        RETURNING id
                        """)
                .param("curp", curp)
                .param("nacimiento", LocalDate.of(1985, 5, 5))
                .query(UUID.class)
                .single();
    }

    private static char letra() {
        return (char) ('A' + ThreadLocalRandom.current().nextInt(26));
    }

    private UUID crearPerfil() {
        return jdbc.sql("INSERT INTO siglim.perfiles (nombre_mostrado) VALUES ('Usuario de prueba') RETURNING id")
                .query(UUID.class)
                .single();
    }

    /** Perfil con un rol de la matriz de la migración, con su ámbito predeterminado. */
    private UUID perfilConRol(String rol) {
        UUID perfil = crearPerfil();
        asignar(perfil, rol);
        return perfil;
    }

    /** Perfil del árbitro: la persona del catálogo queda vinculada a su cuenta (ámbito PROPIO). */
    private UUID perfilConRolYPersona(String rol, UUID persona) {
        UUID perfil = jdbc.sql("""
                        INSERT INTO siglim.perfiles (persona_id, nombre_mostrado)
                        VALUES (:persona, 'Árbitro de prueba')
                        RETURNING id
                        """)
                .param("persona", persona)
                .query(UUID.class)
                .single();
        asignar(perfil, rol);
        return perfil;
    }

    private void asignar(UUID perfil, String rol) {
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, id, liga_id, ambito_predeterminado FROM siglim.roles WHERE codigo = :rol
                        """)
                .param("perfil", perfil)
                .param("rol", rol)
                .update();
    }

    private static void iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
    }
}

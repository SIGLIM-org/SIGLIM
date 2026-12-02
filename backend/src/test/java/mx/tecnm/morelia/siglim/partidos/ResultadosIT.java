package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * H-28.1 contra PostgreSQL real: la Comisión Disciplinaria corrige por resolución el 2-1 de Local
 * contra Visita a un 0-3 por default. Comprueba que el trigger crea la versión 2 vigente y conserva la
 * 1, que {@code calcular_tabla()} cuenta la vigente (RN-022), la auditoría, VAL-010 con las tres
 * resoluciones que no sirven, el permiso y el ámbito de la consulta.
 *
 * <p>Refs: H-28.1, RF-052, RF-093, RN-022, RN-024, VAL-010, VAL-015, VAL-024, DEC-290
 */
class ResultadosIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final String MOTIVO = "Alineación indebida del equipo local según la resolución";

    @Autowired
    private ResultadosService servicio;

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("RF-052 · RN-024 · RN-022: la corrección crea la versión 2 vigente, conserva la 1 y la tabla la cuenta")
    void corrige() {
        Mundo m = sembrar();
        UUID comision = iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));
        assertThat(puntos(m)).as("antes: gana Local 2-1").containsExactly("Local:3", "Visita:0");

        List<ResultadoVersionDto> versiones = servicio.corregir(m.partido(),
                new CorregirResultadoRequest(m.resolucion(), 0, 3, null, null, true, MOTIVO));

        assertThat(versiones).extracting(v -> v.version() + ":" + v.vigente() + ":" + v.golesLocal() + "-"
                + v.golesVisitante() + ":" + v.origen()).containsExactly("2:true:0-3:RESOLUCION", "1:false:2-1:CEDULA");
        ResultadoVersionDto nueva = versiones.getFirst();
        assertThat(nueva.porDefault()).isTrue();
        assertThat(nueva.resolucion().id()).isEqualTo(m.resolucion());
        assertThat(nueva.resolucion().folio()).isEqualTo(m.folio());
        assertThat(nueva.motivo()).isEqualTo(MOTIVO);
        assertThat(nueva.registradoPor().id()).isEqualTo(comision);
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.resultados WHERE partido_id = :p")
                .param("p", m.partido()).query(Integer.class).single()).as("la versión 1 se conserva").isEqualTo(2);
        assertThat(puntos(m)).as("después: la tabla cuenta la vigente").containsExactly("Visita:3", "Local:0");
        assertThat(jdbc.sql("""
                        SELECT motivo FROM siglim.auditoria
                         WHERE modulo = 'M-08' AND accion = 'CORREGIR_RESULTADO' AND entidad_id = :id
                        """).param("id", nueva.id().toString()).query(String.class).list()).containsExactly(MOTIVO);
        assertThat(servicio.versiones(m.partido())).as("la consulta da lo mismo").isEqualTo(versiones);
    }

    @Test
    @DisplayName("VAL-010: sin resolución, con una de otra temporada o sin sanción responde 403 y no crea versiones")
    void sinResolucionValida() {
        Mundo m = sembrar();
        iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));

        for (UUID resolucion : new UUID[] {null, UUID.randomUUID(), m.deOtraTemporada(), m.sinSancion()}) {
            assertThatThrownBy(() -> servicio.corregir(m.partido(),
                    new CorregirResultadoRequest(resolucion, 0, 3, null, null, true, MOTIVO)))
                    .as("resolución %s", resolucion)
                    .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                        assertThat(error.estado()).isEqualTo(HttpStatus.FORBIDDEN);
                        assertThat(error.codigo()).isEqualTo("VAL-010");
                    });
        }
        assertThat(servicio.versiones(m.partido())).singleElement()
                .satisfies(v -> assertThat(v.vigente()).isTrue());
        assertThat(puntos(m)).containsExactly("Local:3", "Visita:0");
    }

    @Test
    @DisplayName("VAL-015: el Programador consulta las versiones pero no corrige")
    void programadorSinPermiso() {
        Mundo m = sembrar();
        iniciarSesion(perfilConRol("PROGRAMADOR"));

        assertThat(servicio.versiones(m.partido())).hasSize(1);
        assertThatThrownBy(() -> servicio.corregir(m.partido(),
                new CorregirResultadoRequest(m.resolucion(), 0, 3, null, null, true, MOTIVO)))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(error.codigo()).isEqualTo(ErroresTecnicos.SIN_PERMISO);
                });
    }

    @Test
    @DisplayName("VAL-024: la Directiva ve las versiones del partido de su club; las de otro club responden 404")
    void ambitoDeClub() {
        Mundo m = sembrar();
        Mundo otro = sembrar();
        iniciarSesion(perfilDeClub(m.clubLocal()));

        assertThat(servicio.versiones(m.partido())).hasSize(1);
        assertThatThrownBy(() -> servicio.versiones(otro.partido())).isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.versiones(UUID.randomUUID())).isInstanceOf(RecursoNoEncontradoException.class);
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private record Mundo(UUID partido, UUID grupo, UUID clubLocal, UUID resolucion, String folio,
                         UUID deOtraTemporada, UUID sinSancion) {
    }

    /**
     * Temporada con un grupo, Local 2-1 Visita con su versión 1 por cédula, y tres resoluciones: una con
     * sanción de la temporada, una sin sanción y una de otra temporada. Sembrado sin triggers.
     */
    private Mundo sembrar() {
        UUID temporada = UUID.randomUUID();
        UUID otraTemporada = UUID.randomUUID();
        UUID categoria = UUID.randomUUID();
        UUID ct = UUID.randomUUID();
        UUID grupo = UUID.randomUUID();
        UUID cancha = UUID.randomUUID();
        UUID jornada = UUID.randomUUID();
        UUID clubLocal = UUID.randomUUID();
        UUID clubVisita = UUID.randomUUID();
        UUID local = UUID.randomUUID();
        UUID visita = UUID.randomUUID();
        UUID partido = UUID.randomUUID();
        UUID cedula = UUID.randomUUID();
        UUID resolutor = perfil("RESOLUTOR");
        UUID[] expedientes = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
        UUID[] resoluciones = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
        String folio = "EXP-PRUEBA-" + temporada.toString().substring(0, 8);
        psql("-c", """
                SET session_replication_role = replica;
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio) VALUES
                  ('%1$s', '%2$s', 'Resultados %1$s', DATE '2031-01-01'),
                  ('%3$s', '%2$s', 'Resultados %3$s', DATE '2030-01-01');
                INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo) VALUES
                  ('%1$s', 1, 'Parámetros de prueba de resultados');
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                  SELECT '%4$s', '%2$s', 'Categoría resultados %4$s', 'LIBRE', coalesce(max(orden), 0) + 1
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego)
                  VALUES ('%5$s', '%1$s', '%4$s', '{7}');
                INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES ('%6$s', '%5$s', 'A');
                INSERT INTO siglim.canchas (id, liga_id, nombre, ubicacion, propietario) VALUES
                  ('%7$s', '%2$s', 'Cancha resultados %7$s', 'UNIDAD_DEPORTIVA', 'LIGA');
                INSERT INTO siglim.jornadas (id, grupo_id, numero, estado_publicacion) VALUES
                  ('%8$s', '%6$s', 1, 'PUBLICADO');
                INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES
                  ('%9$s', '%2$s', 'Club local %9$s'), ('%10$s', '%2$s', 'Club visita %10$s');
                INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre) VALUES
                  ('%11$s', '%9$s', '%6$s', 'Local'), ('%12$s', '%10$s', '%6$s', 'Visita');
                INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                             fin_bloque, estado)
                VALUES ('%13$s', '%8$s', '%11$s', '%12$s', '%7$s', '2031-10-05 09:00-06', '2031-10-05 11:00-06',
                        'FINALIZADO');
                INSERT INTO siglim.resultados (partido_id, version, goles_local, goles_visitante, origen, cedula_id,
                                               motivo)
                VALUES ('%13$s', 1, 2, 1, 'CEDULA', '%14$s', 'Cédula aprobada por el árbitro');
                INSERT INTO siglim.expedientes (id, liga_id, temporada_id, folio, origen, estado) VALUES
                  ('%15$s', '%2$s', '%1$s', '%18$s', 'MANUAL', 'RESUELTO'),
                  ('%16$s', '%2$s', '%1$s', '%18$s-S', 'MANUAL', 'RESUELTO'),
                  ('%17$s', '%2$s', '%3$s', '%18$s-O', 'MANUAL', 'RESUELTO');
                INSERT INTO siglim.resoluciones (id, expediente_id, articulo_id, fundamentos, sin_sancion, resuelta_por)
                SELECT x.id, x.expediente, CASE WHEN x.sin THEN NULL ELSE a.id END, 'Fundamentos de prueba', x.sin,
                       '%22$s'
                  FROM (VALUES ('%19$s'::uuid, '%15$s'::uuid, false), ('%20$s'::uuid, '%16$s'::uuid, true),
                               ('%21$s'::uuid, '%17$s'::uuid, false)) AS x (id, expediente, sin)
                  CROSS JOIN (SELECT id FROM siglim.articulos WHERE liga_id = '%2$s' AND numero = 'DEMO-1') AS a;
                SET session_replication_role = origin;
                """.formatted(temporada, LIGA, otraTemporada, categoria, ct, grupo, cancha, jornada, clubLocal,
                clubVisita, local, visita, partido, cedula, expedientes[0], expedientes[1], expedientes[2], folio,
                resoluciones[0], resoluciones[1], resoluciones[2], resolutor));
        return new Mundo(partido, grupo, clubLocal, resoluciones[0], folio, resoluciones[2], resoluciones[1]);
    }

    /** Equipo y puntos de {@code calcular_tabla()}, en el orden de la tabla. */
    private List<String> puntos(Mundo m) {
        return jdbc.sql("""
                        SELECT e.nombre || ':' || t.puntos
                          FROM siglim.calcular_tabla(:g) t JOIN siglim.equipos e ON e.id = t.equipo_id
                         ORDER BY t.posicion, e.nombre
                        """)
                .param("g", m.grupo()).query(String.class).list();
    }

    private UUID iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
        return perfil;
    }

    private UUID perfil(String nombre) {
        UUID usuarioAuth = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO auth.users (id, email, aud, role)
                        VALUES (:id, :correo, 'authenticated', 'authenticated')
                        """)
                .param("id", usuarioAuth)
                .param("correo", usuarioAuth + "@prueba.mx")
                .update();
        return jdbc.sql("""
                        INSERT INTO siglim.perfiles (usuario_auth_id, nombre_mostrado, correo)
                        VALUES (:usuario, :nombre, :correo)
                        RETURNING id
                        """)
                .param("usuario", usuarioAuth)
                .param("nombre", nombre + " " + usuarioAuth)
                .param("correo", usuarioAuth + "@prueba.mx")
                .query(UUID.class)
                .single();
    }

    /** Cuenta con el rol sembrado y ámbito de liga. */
    private UUID perfilConRol(String codigoRol) {
        UUID perfil = perfil(codigoRol);
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'LIGA' FROM siglim.roles r WHERE r.codigo = :rol
                        """)
                .param("perfil", perfil).param("rol", codigoRol).update();
        return perfil;
    }

    /** Cuenta de la Directiva con ámbito de su club. */
    private UUID perfilDeClub(UUID club) {
        UUID perfil = perfil("DIRECTIVA_CLUB");
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito, club_id)
                        SELECT :perfil, r.id, r.liga_id, 'CLUB', :club FROM siglim.roles r WHERE r.codigo = 'DIRECTIVA_CLUB'
                        """)
                .param("perfil", perfil).param("club", club).update();
        return perfil;
    }
}

package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.FilaTablaDto;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaAprobada;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * B-16.1 contra PostgreSQL real: una jornada con un partido finalizado y otro cancelado cierra y
 * guarda la tabla completa; la consulta por jornada devuelve la foto, responde {@code 409 RF-051}
 * mientras la jornada sigue abierta y respeta el ámbito de club. La foto queda congelada aunque
 * después cambie el resultado oficial, mientras la tabla vigente se sigue calculando (RN-022).
 * Una jornada de liguilla no guarda foto ni aparece en el historial (DEC-300).
 *
 * <p>Refs: B-16.1, B-25.2, RF-051, RF-052, RF-093, RN-022, VAL-024, DEC-300
 */
class TablaHistorialIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");

    @Autowired
    private TablaHistorialService servicio;

    @Autowired
    private TablaPosicionesService tablas;

    @Autowired
    private ApplicationEventPublisher eventos;

    @Autowired
    private PlatformTransactionManager transacciones;

    @Autowired
    private PartidosService partidos;

    @Test
    @DisplayName("RF-051: al cerrar la jornada guarda la tabla, la audita y GET /jornadas/{id}/tabla la devuelve")
    void guardaYConsultaLaFoto() {
        Mundo m = sembrar();
        iniciarSesion(perfilConRol("PRESIDENTE"));

        publicarCierre(m.partidoFinalizado());

        assertThat(cuentaFotos(m.jornadaCerrada())).isEqualTo(1);
        assertThat(jdbc.sql("""
                        SELECT motivo FROM siglim.auditoria
                         WHERE modulo = 'M-08' AND accion = 'GUARDAR_TABLA_HISTORIAL' AND entidad_id = :jornada
                        """).param("jornada", m.jornadaCerrada().toString()).query(String.class).list())
                .containsExactly(TablaHistorialService.MOTIVO_CIERRE);

        TablaHistorialDto foto = servicio.consultar(m.jornadaCerrada());

        assertThat(foto.jornada().id()).isEqualTo(m.jornadaCerrada());
        assertThat(foto.jornada().numero()).isEqualTo(1);
        assertThat(foto.generadaEn()).isNotNull();
        assertThat(foto.tabla()).as("la foto coincide con la tabla calculada al cierre")
                .isEqualTo(tablas.consultar(m.grupo()));
        assertThat(foto.tabla().filas()).extracting(fila -> fila.equipo().nombre() + ":" + fila.puntos())
                .containsExactly("Alfa:3", "Beta:0");
        assertThat(servicio.listar(m.grupo())).singleElement().satisfies(resumen -> {
            assertThat(resumen.jornada().id()).isEqualTo(m.jornadaCerrada());
            assertThat(resumen.jornada().numero()).isEqualTo(1);
            assertThat(resumen.generadaEn()).isNotNull();
        });
    }

    @Test
    @DisplayName("RF-051: una jornada con un partido pendiente responde 409 y no guarda foto")
    void jornadaAbierta() {
        Mundo m = sembrar();
        iniciarSesion(perfilConRol("PRESIDENTE"));

        publicarCierre(m.partidoProgramado());

        assertThat(cuentaFotos(m.jornadaAbierta())).isZero();
        assertThatThrownBy(() -> servicio.consultar(m.jornadaAbierta()))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.codigo()).isEqualTo("RF-051");
                    assertThat(error.getMessage()).contains("todavía no ha cerrado");
                });
    }

    @Test
    @DisplayName("RF-051: dos cierres del mismo partido no duplican la foto ni la auditoría")
    void idempotente() {
        Mundo m = sembrar();
        iniciarSesion(perfilConRol("PRESIDENTE"));

        publicarCierre(m.partidoFinalizado());
        publicarCierre(m.partidoFinalizado());

        assertThat(cuentaFotos(m.jornadaCerrada())).isEqualTo(1);
        assertThat(jdbc.sql("""
                        SELECT count(*) FROM siglim.auditoria
                         WHERE modulo = 'M-08' AND accion = 'GUARDAR_TABLA_HISTORIAL' AND entidad_id = :jornada
                        """).param("jornada", m.jornadaCerrada().toString()).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    @DisplayName("RF-051: la foto no cambia cuando después se corrige el resultado; la tabla vigente sí")
    void fotoCongelada() {
        Mundo m = sembrar();
        iniciarSesion(perfilConRol("PRESIDENTE"));
        publicarCierre(m.partidoFinalizado());
        TablaHistorialDto foto = servicio.consultar(m.jornadaCerrada());

        psql("-c", """
                SET session_replication_role = replica;
                UPDATE siglim.resultados SET goles_local = 5, goles_visitante = 0
                 WHERE partido_id = '%s' AND vigente;
                SET session_replication_role = origin;
                """.formatted(m.partidoFinalizado()));

        TablaPosicionesDto vigente = tablas.consultar(m.grupo());
        assertThat(vigente.filas()).filteredOn(fila -> fila.equipo().id().equals(m.alfa()))
                .extracting(FilaTablaDto::gf).containsExactly(5);
        assertThat(servicio.consultar(m.jornadaCerrada()).tabla()).as("la foto conserva el 2-1 del cierre")
                .isEqualTo(foto.tabla());
        assertThat(servicio.consultar(m.jornadaCerrada()).tabla().filas())
                .filteredOn(fila -> fila.equipo().id().equals(m.alfa()))
                .extracting(FilaTablaDto::gf).containsExactly(2);
    }

    @Test
    @DisplayName("VAL-024: la Directiva ve la foto de su grupo y no la de otro grupo ni una jornada inexistente")
    void ambitoDeClub() {
        Mundo propio = sembrar();
        Mundo ajeno = sembrar();
        iniciarSesion(perfilConRol("PRESIDENTE"));
        publicarCierre(propio.partidoFinalizado());
        publicarCierre(ajeno.partidoFinalizado());

        iniciarSesion(perfilDeClub(propio.clubAlfa()));

        assertThat(servicio.consultar(propio.jornadaCerrada()).jornada().id()).isEqualTo(propio.jornadaCerrada());
        assertThat(servicio.listar(propio.grupo())).extracting(foto -> foto.jornada().id())
                .containsExactly(propio.jornadaCerrada());
        assertThatThrownBy(() -> servicio.listar(ajeno.grupo())).isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.listar(UUID.randomUUID()))
                .isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.consultar(ajeno.jornadaCerrada()))
                .isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.consultar(UUID.randomUUID()))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-051 · DEC-274: cancelar el último partido pendiente cierra la jornada y guarda su tabla")
    void cancelarElUltimoCierraLaJornada() {
        Mundo m = sembrar();
        UUID finalizado = UUID.randomUUID();
        psql("-c", """
                SET session_replication_role = replica;
                UPDATE siglim.jornadas SET estado_publicacion = 'PUBLICADO' WHERE id = '%1$s';
                INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                             fin_bloque, estado)
                SELECT '%2$s', jornada_id, equipo_visitante_id, equipo_local_id, cancha_id, inicio - interval '3 hours',
                       fin_bloque - interval '3 hours', 'FINALIZADO'
                  FROM siglim.partidos WHERE id = '%3$s';
                INSERT INTO siglim.resultados (partido_id, version, goles_local, goles_visitante, origen, resolucion_id, motivo)
                VALUES ('%2$s', 1, 0, 0, 'RESOLUCION', '%4$s', 'prueba de la foto al cancelar');
                SET session_replication_role = origin;
                """.formatted(m.jornadaAbierta(), finalizado, m.partidoProgramado(), UUID.randomUUID()));
        iniciarSesion(perfilConRol("PROGRAMADOR"));

        partidos.transicionar(m.partidoProgramado(), new TransicionPartidoRequest(EstadoPartido.CANCELADO,
                "La cancha quedó inundada y no hay fecha", null, null));

        assertThat(cuentaFotos(m.jornadaAbierta())).isEqualTo(1);
        assertThat(jdbc.sql("""
                        SELECT count(*) FROM siglim.auditoria
                         WHERE accion = 'GUARDAR_TABLA_HISTORIAL' AND entidad_id = :jornada
                           AND detalle ->> 'cancelados' = '1' AND detalle ->> 'finalizados' = '1'
                        """).param("jornada", m.jornadaAbierta().toString()).query(Integer.class).single())
                .isEqualTo(1);
        iniciarSesion(perfilConRol("PRESIDENTE"));
        assertThat(servicio.consultar(m.jornadaAbierta()).tabla().filas()).hasSize(2);
    }

    @Test
    @DisplayName("DEC-300: cerrar una jornada de liguilla no guarda foto y no aparece en el historial")
    void liguillaSinFoto() {
        Mundo m = sembrar();
        iniciarSesion(perfilConRol("PRESIDENTE"));
        publicarCierre(m.partidoFinalizado());
        UUID jornadaLiguilla = UUID.randomUUID();
        UUID partidoLiguilla = UUID.randomUUID();
        psql("-c", """
                SET session_replication_role = replica;
                INSERT INTO siglim.fases (grupo_id, parametros_id, estado)
                SELECT '%1$s', p.id, 'EN_JUEGO'
                  FROM siglim.grupos g
                  JOIN siglim.categorias_temporada ct ON ct.id = g.categoria_temporada_id
                  JOIN siglim.parametros_temporada p ON p.temporada_id = ct.temporada_id
                 WHERE g.id = '%1$s';
                INSERT INTO siglim.jornadas (id, grupo_id, fase_id, numero)
                SELECT '%2$s', '%1$s', f.id, 1 FROM siglim.fases f WHERE f.grupo_id = '%1$s';
                INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                             fin_bloque, estado)
                SELECT '%3$s', '%2$s', equipo_local_id, equipo_visitante_id, cancha_id,
                       inicio + interval '30 days', fin_bloque + interval '30 days', 'FINALIZADO'
                  FROM siglim.partidos WHERE id = '%4$s';
                INSERT INTO siglim.resultados (partido_id, version, goles_local, goles_visitante, origen, resolucion_id,
                                               motivo)
                VALUES ('%3$s', 1, 1, 0, 'RESOLUCION', '%5$s', 'prueba de liguilla');
                SET session_replication_role = origin;
                """.formatted(m.grupo(), jornadaLiguilla, partidoLiguilla, m.partidoFinalizado(), UUID.randomUUID()));

        publicarCierre(partidoLiguilla);

        assertThat(cuentaFotos(jornadaLiguilla)).isZero();
        assertThat(servicio.listar(m.grupo())).extracting(resumen -> resumen.jornada().id())
                .containsExactly(m.jornadaCerrada());
    }

    private record Mundo(UUID grupo, UUID jornadaCerrada, UUID jornadaAbierta, UUID partidoFinalizado,
                         UUID partidoProgramado, UUID alfa, UUID clubAlfa) {
    }

    /**
     * Una temporada nueva con Alfa 2-1 Beta en la jornada 1 y otro partido cancelado; la jornada 2
     * sigue abierta con un partido programado. Se siembra sin triggers, como {@code prueba_tabla.sql}.
     */
    private Mundo sembrar() {
        UUID temporada = UUID.randomUUID();
        UUID categoria = UUID.randomUUID();
        UUID ct = UUID.randomUUID();
        UUID grupo = UUID.randomUUID();
        UUID cancha = UUID.randomUUID();
        UUID jornadaCerrada = UUID.randomUUID();
        UUID jornadaAbierta = UUID.randomUUID();
        UUID clubAlfa = UUID.randomUUID();
        UUID clubBeta = UUID.randomUUID();
        UUID alfa = UUID.randomUUID();
        UUID beta = UUID.randomUUID();
        UUID partidoFinalizado = UUID.randomUUID();
        UUID partidoCancelado = UUID.randomUUID();
        UUID partidoProgramado = UUID.randomUUID();
        String sql = """
                SET session_replication_role = replica;
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio) VALUES
                  ('%1$s', '%2$s', 'Historial %1$s', DATE '2031-01-01');
                INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo) VALUES
                  ('%1$s', 1, 'Parámetros de prueba de la foto de la tabla');
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                  SELECT '%3$s', '%2$s', 'Categoría historial %3$s', 'LIBRE', coalesce(max(orden), 0) + 1
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego)
                  VALUES ('%4$s', '%1$s', '%3$s', '{7}');
                INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES ('%5$s', '%4$s', 'A');
                INSERT INTO siglim.canchas (id, liga_id, nombre, ubicacion, propietario) VALUES
                  ('%6$s', '%2$s', 'Cancha historial %6$s', 'UNIDAD_DEPORTIVA', 'LIGA');
                INSERT INTO siglim.jornadas (id, grupo_id, numero) VALUES
                  ('%7$s', '%5$s', 1), ('%8$s', '%5$s', 2);
                INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES
                  ('%9$s', '%2$s', 'Club Alfa historial %9$s'), ('%10$s', '%2$s', 'Club Beta historial %10$s');
                INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre) VALUES
                  ('%11$s', '%9$s', '%5$s', 'Alfa'), ('%12$s', '%10$s', '%5$s', 'Beta');
                INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                             fin_bloque, estado) VALUES
                  ('%13$s', '%7$s', '%11$s', '%12$s', '%6$s', '2031-10-01 09:00-06', '2031-10-01 11:00-06',
                   'FINALIZADO'),
                  ('%14$s', '%7$s', '%12$s', '%11$s', '%6$s', '2031-10-01 11:00-06', '2031-10-01 13:00-06',
                   'CANCELADO'),
                  ('%15$s', '%8$s', '%11$s', '%12$s', '%6$s', '2031-10-08 09:00-06', '2031-10-08 11:00-06',
                   'PROGRAMADO');
                INSERT INTO siglim.resultados (partido_id, version, goles_local, goles_visitante, origen, resolucion_id,
                                               motivo)
                VALUES ('%13$s', 1, 2, 1, 'RESOLUCION', '%16$s', 'prueba de la foto');
                SET session_replication_role = origin;
                """.formatted(temporada, LIGA, categoria, ct, grupo, cancha, jornadaCerrada, jornadaAbierta, clubAlfa,
                clubBeta, alfa, beta, partidoFinalizado, partidoCancelado, partidoProgramado, UUID.randomUUID());
        psql("-c", sql);
        return new Mundo(grupo, jornadaCerrada, jornadaAbierta, partidoFinalizado, partidoProgramado, alfa, clubAlfa);
    }

    /** Publica el evento de cédula aprobada en una transacción, como lo hace {@code CedulaService}. */
    private void publicarCierre(UUID partido) {
        new TransactionTemplate(transacciones).executeWithoutResult(estado ->
                eventos.publishEvent(new CedulaAprobada(LIGA, UUID.randomUUID(), partido, UUID.randomUUID(), false)));
    }

    private int cuentaFotos(UUID jornada) {
        return jdbc.sql("SELECT count(*) FROM siglim.tabla_historial WHERE jornada_id = :jornada")
                .param("jornada", jornada).query(Integer.class).single();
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

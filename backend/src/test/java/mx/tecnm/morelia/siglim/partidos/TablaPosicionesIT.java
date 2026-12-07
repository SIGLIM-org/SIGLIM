package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.FilaTablaDto;
import mx.tecnm.morelia.siglim.temporadas.CriterioDesempate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * H-18.1 contra PostgreSQL real con el conjunto de desempates de
 * {@code supabase/pruebas/prueba_tabla.sql}, sembrado sin triggers en un grupo propio: Zeta 1-0 Alfa,
 * Alfa 1-0 Beta y Beta 1-0 Zeta dejan un triple empate total que solo resuelve el sorteo; un cuarto
 * partido Beta 1-1 Alfa lo rompe por enfrentamiento directo. Comprueba que la respuesta coincide con
 * {@code calcular_tabla()}, que el sorteo queda guardado y auditado, y los permisos y el ámbito.
 *
 * <p>Refs: H-18.1, RF-049, RF-050, RF-053, RF-055, RF-093, VAL-011, VAL-015, VAL-024, RN-022, DEC-27
 */
class TablaPosicionesIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final String MOTIVO = "Sorteo con moneda ante los delegados de los tres clubes";

    @Autowired
    private TablaPosicionesService servicio;

    @Test
    @DisplayName("DEC-27: el triple empate total comparte la posición 1 y queda como empate pendiente")
    void triplePendiente() {
        Mundo m = sembrar(false);
        iniciarSesion(perfilConRol("PRESIDENTE"));

        TablaPosicionesDto tabla = servicio.consultar(m.grupo());

        assertThat(tabla.filas()).extracting(f -> f.equipo().nombre() + ":" + f.posicion())
                .containsExactly("Alfa:1", "Beta:1", "Zeta:1");
        assertThat(tabla.filas()).extracting(FilaTablaDto::definidoPor).containsOnlyNulls();
        assertThat(tabla.filas()).allSatisfy(fila -> {
            assertThat(fila.pj()).isEqualTo(2);
            assertThat(fila.puntos()).isEqualTo(3);
            assertThat(fila.dg()).isZero();
        });
        assertThat(tabla.empatesPendientes()).singleElement().satisfies(empate -> {
            assertThat(empate.posicion()).isEqualTo(1);
            assertThat(empate.equipoIds()).containsExactlyInAnyOrder(m.zeta(), m.alfa(), m.beta());
        });
        assertThat(tabla.parametros().esDemo()).isTrue();
        assertThat(tabla.parametros().admiteSorteo()).isTrue();
        assertThat(tabla.parametros().criteriosDesempate()).first().isEqualTo(CriterioDesempate.PUNTOS);
        assertThat(tabla.filas()).extracting(f -> f.posicion() + ":" + f.equipo().id() + ":" + f.puntos())
                .as("la misma tabla que calcular_tabla (RN-022)").containsExactlyElementsOf(calcularTabla(m.grupo()));
    }

    @Test
    @DisplayName("DEC-27: el sorteo del Presidente decide el triple empate, se guarda con su autor y se audita")
    void sorteo() {
        Mundo m = sembrar(false);
        UUID presidente = iniciarSesion(perfilConRol("PRESIDENTE"));

        TablaPosicionesDto tabla = servicio.registrarSorteo(m.grupo(),
                new RegistrarSorteoRequest(List.of(m.beta(), m.zeta(), m.alfa()), MOTIVO));

        assertThat(tabla.filas()).extracting(f -> f.equipo().nombre() + ":" + f.posicion())
                .containsExactly("Beta:1", "Zeta:2", "Alfa:3");
        assertThat(tabla.filas()).extracting(FilaTablaDto::definidoPor).containsOnly(CriterioDesempate.SORTEO);
        assertThat(tabla.filas()).extracting(FilaTablaDto::ordenSorteo).containsExactly(1, 2, 3);
        assertThat(tabla.empatesPendientes()).isEmpty();
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.sorteos_desempate WHERE grupo_id = :g AND registrado_por = :p")
                .param("g", m.grupo()).param("p", presidente).query(Integer.class).single()).isEqualTo(3);
        assertThat(jdbc.sql("""
                        SELECT motivo FROM siglim.auditoria
                         WHERE modulo = 'M-08' AND accion = 'REGISTRAR_SORTEO' AND entidad_id = :g
                        """).param("g", m.grupo().toString()).query(String.class).list()).containsExactly(MOTIVO);
        assertThat(servicio.consultar(m.grupo())).as("la consulta ya aplica el sorteo").isEqualTo(tabla);
    }

    @Test
    @DisplayName("RF-050: el enfrentamiento directo separa a Alfa y Beta y lo dice; Zeta no empató en puntos")
    void enfrentamientoDirecto() {
        Mundo m = sembrar(true);
        iniciarSesion(perfilConRol("PRESIDENTE"));

        TablaPosicionesDto tabla = servicio.consultar(m.grupo());

        assertThat(tabla.filas()).extracting(f -> f.equipo().nombre() + ":" + f.posicion() + ":" + f.definidoPor())
                .containsExactly("Alfa:1:ENFRENTAMIENTO_DIRECTO", "Beta:2:ENFRENTAMIENTO_DIRECTO", "Zeta:3:null");
        assertThat(tabla.empatesPendientes()).isEmpty();
        assertThat(tabla.filas().getFirst().indicadores().efectividad()).as("4 de 9 puntos posibles")
                .isEqualByComparingTo("44.4");
    }

    @Test
    @DisplayName("VAL-011: sortear solo una parte del empate responde 409 y no guarda nada")
    void sorteoParcial() {
        Mundo m = sembrar(false);
        iniciarSesion(perfilConRol("PRESIDENTE"));

        assertThatThrownBy(() -> servicio.registrarSorteo(m.grupo(),
                new RegistrarSorteoRequest(List.of(m.beta(), m.zeta()), MOTIVO)))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.codigo()).isEqualTo("VAL-011");
                });
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.sorteos_desempate WHERE grupo_id = :g")
                .param("g", m.grupo()).query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("VAL-015: el Programador consulta la tabla pero no registra el sorteo")
    void programadorSinSorteo() {
        Mundo m = sembrar(false);
        iniciarSesion(perfilConRol("PROGRAMADOR"));

        assertThat(servicio.consultar(m.grupo()).filas()).hasSize(3);
        assertThatThrownBy(() -> servicio.registrarSorteo(m.grupo(),
                new RegistrarSorteoRequest(List.of(m.beta(), m.zeta(), m.alfa()), MOTIVO)))
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error -> assertThat(error.estado()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("VAL-024: la Directiva ve la tabla del grupo de su club y no la de otro grupo (404)")
    void ambitoDeClub() {
        Mundo m = sembrar(false);
        Mundo otro = sembrar(false);
        iniciarSesion(perfilDeClub(m.clubZeta()));

        assertThat(servicio.consultar(m.grupo()).filas()).hasSize(3);
        assertThatThrownBy(() -> servicio.consultar(otro.grupo())).isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.consultar(UUID.randomUUID())).isInstanceOf(RecursoNoEncontradoException.class);
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private record Mundo(UUID grupo, UUID zeta, UUID alfa, UUID beta, UUID clubZeta) {
    }

    /**
     * El conjunto de {@code prueba_tabla.sql} en una temporada nueva con parámetros de demostración
     * (los criterios de DEC-27, con sorteo al final).
     *
     * @param conEmpateBetaAlfa agrega el cuarto partido, Beta 1-1 Alfa
     */
    private Mundo sembrar(boolean conEmpateBetaAlfa) {
        UUID temporada = UUID.randomUUID();
        UUID categoria = UUID.randomUUID();
        UUID ct = UUID.randomUUID();
        UUID grupo = UUID.randomUUID();
        UUID cancha = UUID.randomUUID();
        UUID jornada = UUID.randomUUID();
        UUID[] clubes = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
        Mundo m = new Mundo(grupo, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), clubes[0]);
        StringBuilder sql = new StringBuilder("SET session_replication_role = replica;\n");
        sql.append("""
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio) VALUES
                  ('%1$s', '%2$s', 'Tabla %1$s', DATE '2031-01-01');
                INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo) VALUES
                  ('%1$s', 1, 'Parámetros de prueba de la tabla');
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                  SELECT '%3$s', '%2$s', 'Categoría tabla %3$s', 'LIBRE', coalesce(max(orden), 0) + 1
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego)
                  VALUES ('%4$s', '%1$s', '%3$s', '{7}');
                INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES ('%5$s', '%4$s', 'A');
                INSERT INTO siglim.canchas (id, liga_id, nombre, ubicacion, propietario) VALUES
                  ('%6$s', '%2$s', 'Cancha tabla %6$s', 'UNIDAD_DEPORTIVA', 'LIGA');
                INSERT INTO siglim.jornadas (id, grupo_id, numero) VALUES ('%7$s', '%5$s', 1);
                """.formatted(temporada, LIGA, categoria, ct, grupo, cancha, jornada));
        UUID[] equipos = {m.zeta(), m.alfa(), m.beta()};
        String[] nombres = {"Zeta", "Alfa", "Beta"};
        for (int i = 0; i < equipos.length; i++) {
            sql.append("""
                    INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES ('%1$s', '%2$s', 'Club tabla %1$s');
                    INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre) VALUES ('%3$s', '%1$s', '%4$s', '%5$s');
                    """.formatted(clubes[i], LIGA, equipos[i], grupo, nombres[i]));
        }
        partido(sql, jornada, cancha, m.zeta(), m.alfa(), 1, 0, 1);
        partido(sql, jornada, cancha, m.alfa(), m.beta(), 1, 0, 2);
        partido(sql, jornada, cancha, m.beta(), m.zeta(), 1, 0, 3);
        if (conEmpateBetaAlfa) {
            partido(sql, jornada, cancha, m.beta(), m.alfa(), 1, 1, 4);
        }
        sql.append("SET session_replication_role = origin;\n");
        psql("-c", sql.toString());
        return m;
    }

    /** Partido {@code FINALIZADO} con resultado oficial vigente, como en {@code prueba_tabla.sql}. */
    private static void partido(StringBuilder sql, UUID jornada, UUID cancha, UUID local, UUID visitante,
            int golesLocal, int golesVisitante, int dia) {
        UUID partido = UUID.randomUUID();
        sql.append("""
                INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                             fin_bloque, estado)
                VALUES ('%1$s', '%2$s', '%3$s', '%4$s', '%5$s', '2031-10-0%6$d 09:00-06', '2031-10-0%6$d 11:00-06',
                        'FINALIZADO');
                INSERT INTO siglim.resultados (partido_id, version, goles_local, goles_visitante, origen, resolucion_id,
                                               motivo)
                VALUES ('%1$s', 1, %7$d, %8$d, 'RESOLUCION', '%9$s', 'prueba');
                """.formatted(partido, jornada, local, visitante, cancha, dia, golesLocal, golesVisitante,
                UUID.randomUUID()));
    }

    private List<String> calcularTabla(UUID grupo) {
        return jdbc.sql("SELECT posicion || ':' || equipo_id || ':' || puntos FROM siglim.calcular_tabla(:g)")
                .param("g", grupo).query(String.class).list();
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

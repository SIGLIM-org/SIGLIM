package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.ResolverExpedienteRequest.SancionRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * B-23.1 contra PostgreSQL real: al resolver un expediente con multa se crea, en la misma transacción, un cobro
 * {@code MULTA} {@code PENDIENTE} ligado a la sanción y cargado al club que corresponde, con su auditoría; si no
 * hay a quién cargarlo, la resolución completa se revierte.
 *
 * <p>Escenario: un club con el equipo Halcones, una persona registrada en Halcones en la temporada y otra sin
 * registro; un expediente manual {@code EN_REVISION}.
 *
 * <p>Refs: B-23.1, RF-133, RF-093, RNF-004, DEC-30
 */
class CobroMultaIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final String FUNDAMENTOS = "Hechos acreditados con el informe arbitral.";

    @Autowired
    private ExpedientesService servicio;

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("RF-133: la multa a un jugador crea un cobro MULTA PENDIENTE a su club y equipo, auditado con la resolución")
    void multaDeJugador() {
        Mundo m = sembrar();
        UUID articulo = articulo("JUGADOR", "500.00");
        iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));

        servicio.resolver(m.expediente(), new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(new SancionRequest(null, null, m.registrada(), null, null, null, null,
                        new BigDecimal("750.50"), null, null))));

        UUID sancion = jdbc.sql("""
                        SELECT s.id FROM siglim.sanciones s JOIN siglim.resoluciones r ON r.id = s.resolucion_id
                         WHERE r.expediente_id = :id
                        """).param("id", m.expediente()).query(UUID.class).single();
        assertThat(jdbc.sql("""
                        SELECT tipo || ' ' || estado || ' ' || monto || ' ' || club_id || ' ' || equipo_id
                               || ' ' || (fecha_limite - periodo_inicio) || ' ' || concepto
                          FROM siglim.cobros WHERE sancion_id = :id
                        """).param("id", sancion).query(String.class).single())
                .isEqualTo("MULTA PENDIENTE 750.50 " + m.club() + " " + m.halcones() + " 15 Multa · Expediente "
                        + m.folio() + " · Art. " + numero(articulo));
        UUID cobro = jdbc.sql("SELECT id FROM siglim.cobros WHERE sancion_id = :id").param("id", sancion)
                .query(UUID.class).single();
        assertThat(jdbc.sql("""
                        SELECT modulo || ':' || (detalle ->> 'sancionId') FROM siglim.auditoria
                         WHERE accion = 'GENERAR_COBRO' AND entidad_id = :id
                        """).param("id", cobro.toString()).query(String.class).single())
                .isEqualTo("M-13:" + sancion);
        assertThat(jdbc.sql("""
                        SELECT detalle -> 'efectos' ->> 'cobrosDeMulta' FROM siglim.auditoria
                         WHERE accion = 'RESOLVER_EXPEDIENTE' AND entidad_id = :id
                        """).param("id", m.expediente().toString()).query(String.class).single())
                .contains(cobro.toString());
    }

    @Test
    @DisplayName("RF-133: la multa a un club crea su cobro sin equipo con el monto del artículo")
    void multaDeClub() {
        Mundo m = sembrar();
        UUID articulo = articulo("CLUB", "1200.00");
        iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));

        servicio.resolver(m.expediente(), new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(new SancionRequest(null, null, null, null, m.club(), null, null, null, null, null))));

        assertThat(jdbc.sql("""
                        SELECT c.estado || ' ' || c.monto || ' ' || c.club_id || ' ' || coalesce(c.equipo_id::text, 'sin equipo')
                          FROM siglim.cobros c
                          JOIN siglim.sanciones s ON s.id = c.sancion_id
                          JOIN siglim.resoluciones r ON r.id = s.resolucion_id
                         WHERE r.expediente_id = :id
                        """).param("id", m.expediente()).query(String.class).single())
                .isEqualTo("PENDIENTE 1200.00 " + m.club() + " sin equipo");
    }

    @Test
    @DisplayName("RNF-004: un jugador sin registro en la temporada responde 422 RF-133 y la resolución completa se revierte")
    void jugadorSinRegistroSeRevierte() {
        Mundo m = sembrar();
        UUID articulo = articulo("JUGADOR", "500.00");
        iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));

        assertThatThrownBy(() -> servicio.resolver(m.expediente(), new ResolverExpedienteRequest(articulo, FUNDAMENTOS,
                false, List.of(new SancionRequest(null, null, m.sinRegistro(), null, null, null, null, null, null,
                        null)))))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
                    assertThat(error.codigo()).isEqualTo("RF-133");
                });

        assertThat(jdbc.sql("SELECT estado::text FROM siglim.expedientes WHERE id = :id").param("id", m.expediente())
                .query(String.class).single()).isEqualTo("EN_REVISION");
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.resoluciones WHERE expediente_id = :id")
                .param("id", m.expediente()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.cobros WHERE club_id = :id").param("id", m.club())
                .query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("""
                        SELECT count(*) FROM siglim.auditoria
                         WHERE entidad_id = :id AND accion = 'RESOLVER_EXPEDIENTE'
                        """).param("id", m.expediente().toString()).query(Integer.class).single()).isZero();
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private record Mundo(UUID club, UUID halcones, UUID registrada, UUID sinRegistro, UUID expediente, String folio) {
    }

    /** Siembra sin triggers el escenario de la clase. */
    private Mundo sembrar() {
        UUID[] id = new UUID[11];
        for (int i = 0; i < id.length; i++) {
            id[i] = UUID.randomUUID();
        }
        String folio = "EXP-B23-" + id[0].toString().substring(0, 8);
        psql("-c", """
                SET session_replication_role = replica;
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio) VALUES
                  ('%1$s', '%2$s', 'Multas %1$s', DATE '2033-01-01');
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                  SELECT '%3$s', '%2$s', 'Categoría multas %3$s', 'LIBRE', coalesce(max(orden), 0) + 1
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego)
                  VALUES ('%4$s', '%1$s', '%3$s', '{7}');
                INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES ('%5$s', '%4$s', 'A');
                INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES ('%6$s', '%2$s', 'Club multas %6$s');
                INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre) VALUES ('%7$s', '%6$s', '%5$s', 'Halcones');
                INSERT INTO siglim.personas (id, curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                  VALUES ('%8$s', '%12$s', 'Persona', 'Multada', 'Prueba', DATE '1998-01-01'),
                         ('%9$s', '%13$s', 'Persona', 'Sin registro', 'Prueba', DATE '1997-01-01');
                INSERT INTO siglim.registros_jugador (id, persona_id, equipo_id, temporada_id, estado, alta_en)
                  VALUES ('%10$s', '%8$s', '%7$s', '%1$s', 'ACTIVO', DATE '2033-01-02');
                INSERT INTO siglim.expedientes (id, liga_id, temporada_id, folio, origen, estado) VALUES
                  ('%11$s', '%2$s', '%1$s', '%14$s', 'MANUAL', 'EN_REVISION');
                SET session_replication_role = origin;
                """.formatted(id[0], LIGA, id[1], id[2], id[3], id[4], id[5], id[6], id[7], id[8], id[9], curp(),
                curp(), folio));
        return new Mundo(id[4], id[5], id[6], id[7], id[9], folio);
    }

    private static String curp() {
        return "XEXC" + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000)) + "HMNXXX"
                + String.format("%02d", ThreadLocalRandom.current().nextInt(100));
    }

    private UUID articulo(String sujeto, String monto) {
        return jdbc.sql("""
                        INSERT INTO siglim.articulos (liga_id, numero, descripcion, tipo_sancion, sujeto, efecto,
                                                      monto_multa)
                        VALUES (:liga, :numero, 'Artículo de prueba de multas', 'MULTA',
                                CAST(:sujeto AS siglim.sujeto_sancion), 'HACIA_ADELANTE', CAST(:monto AS numeric))
                        RETURNING id
                        """)
                .param("liga", LIGA).param("numero", "B23-" + ThreadLocalRandom.current().nextInt(1_000_000))
                .param("sujeto", sujeto).param("monto", monto)
                .query(UUID.class).single();
    }

    private String numero(UUID articulo) {
        return jdbc.sql("SELECT numero FROM siglim.articulos WHERE id = :id").param("id", articulo)
                .query(String.class).single();
    }

    private void iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
    }

    private UUID perfilConRol(String codigoRol) {
        UUID usuarioAuth = UUID.randomUUID();
        jdbc.sql("INSERT INTO auth.users (id, email, aud, role) VALUES (:id, :correo, 'authenticated', 'authenticated')")
                .param("id", usuarioAuth).param("correo", usuarioAuth + "@prueba.mx").update();
        UUID perfil = jdbc.sql("""
                        INSERT INTO siglim.perfiles (usuario_auth_id, nombre_mostrado, correo)
                        VALUES (:usuario, :nombre, :correo) RETURNING id
                        """)
                .param("usuario", usuarioAuth).param("nombre", codigoRol + " " + usuarioAuth)
                .param("correo", usuarioAuth + "@prueba.mx").query(UUID.class).single();
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'LIGA' FROM siglim.roles r WHERE r.codigo = :rol
                        """).param("perfil", perfil).param("rol", codigoRol).update();
        return perfil;
    }
}

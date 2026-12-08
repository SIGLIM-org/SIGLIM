package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.MovimientoDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * B-24.1 contra PostgreSQL real: cada prueba siembra, sin triggers, una temporada propia con «Primera»
 * (3 equipos) y «Segunda» (5 equipos, superior «Primera»), todos contra todos con resultados oficiales
 * vigentes, como {@code LiguillaIT}. El primero de Segunda tiene un adeudo y el club del segundo ya tiene
 * equipo en Primera. Comprueba lo que queda guardado y auditado, la separación de funciones y que una
 * propuesta vigente no se duplica.
 *
 * <p>Refs: B-24.1, RF-069 a RF-075, RF-093, RN-035, RN-052, DEC-312 a DEC-316
 */
class PropuestaMovimientoIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final String MOTIVO = "Coincide con la tabla final y con los adeudos registrados";

    @Autowired
    private PropuestaMovimientoService servicio;

    @Test
    @DisplayName("RF-073, RN-052: guarda la propuesta con las exclusiones, la versión de reglas y la auditoría")
    void generaYValida() {
        Mundo m = sembrar();
        UUID programador = iniciarSesion(perfilConRol("PROGRAMADOR"));

        PropuestaMovimientoDto propuesta = servicio.generar(m.temporada());

        assertThat(propuesta.estado()).isEqualTo(EstadoPropuestaMovimiento.PROPUESTA);
        assertThat(propuesta.generadaPor().id()).isEqualTo(programador);
        assertThat(propuesta.reglas().version()).as("la versión vigente, no la 1").isEqualTo(2);
        assertThat(propuesta.reglas().esDemo()).isTrue();
        assertThat(propuesta.categoriasOmitidas()).isEmpty();
        assertThat(propuesta.movimientos()).extracting(mv -> mv.equipo().id(), MovimientoDto::tipo,
                        MovimientoDto::posicionFinal, MovimientoDto::excluido, MovimientoDto::motivoExclusion)
                .containsExactly(
                        tuple(m.primera().get(2), TipoMovimiento.DESCENSO, 3, false, null),
                        tuple(m.segunda().get(0), TipoMovimiento.ASCENSO, 1, true,
                                "Tiene adeudos pendientes o vencidos"),
                        tuple(m.segunda().get(1), TipoMovimiento.ASCENSO, 2, true,
                                "Su club ya tiene equipo en Primera " + m.sufijo()),
                        tuple(m.segunda().get(2), TipoMovimiento.ASCENSO, 3, false, null),
                        tuple(m.segunda().get(3), TipoMovimiento.ASCENSO, 4, false, null));
        assertThat(jdbc.sql("SELECT parametros_id FROM siglim.propuestas_movimiento WHERE id = :p")
                .param("p", propuesta.id()).query(UUID.class).single()).isEqualTo(m.parametrosVigentes());
        Map<String, Object> generacion = jdbc.sql("""
                        SELECT perfil_id, (detalle->>'excluidos')::int AS excluidos
                          FROM siglim.auditoria
                         WHERE modulo = 'M-10' AND accion = 'GENERAR_PROPUESTA_MOVIMIENTO' AND entidad_id = :p
                        """).param("p", propuesta.id().toString()).query().singleRow();
        assertThat(generacion.get("perfil_id")).isEqualTo(programador);
        assertThat(generacion.get("excluidos")).isEqualTo(2);

        assertThatThrownBy(() -> servicio.generar(m.temporada())).isInstanceOfSatisfying(ReglaNegocioException.class,
                error -> assertThat(error.codigo()).isEqualTo("RF-073"));
        assertThatThrownBy(() -> servicio.resolver(propuesta.id(), new ResolverPropuestaMovimientoRequest(
                DecisionPropuestaMovimiento.VALIDADA, MOTIVO)))
                .as("el Programador no tiene el permiso de aprobar")
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error -> assertThat(error.codigo()).isEqualTo("VAL-015"));

        UUID presidente = iniciarSesion(perfilConRol("PRESIDENTE"));
        PropuestaMovimientoDto validada = servicio.resolver(propuesta.id(), new ResolverPropuestaMovimientoRequest(
                DecisionPropuestaMovimiento.VALIDADA, MOTIVO));

        assertThat(validada.estado()).isEqualTo(EstadoPropuestaMovimiento.VALIDADA);
        assertThat(validada.validadaPor().id()).isEqualTo(presidente);
        assertThat(validada.observaciones()).isEqualTo(MOTIVO);
        assertThat(validada.movimientos()).isEqualTo(propuesta.movimientos());
        assertThat(jdbc.sql("""
                        SELECT motivo FROM siglim.auditoria
                         WHERE modulo = 'M-10' AND accion = 'VALIDAR_PROPUESTA_MOVIMIENTO' AND entidad_id = :p
                        """).param("p", propuesta.id().toString()).query(String.class).single()).isEqualTo(MOTIVO);
        assertThat(servicio.listar(m.temporada())).extracting(PropuestaMovimientoDto::id)
                .containsExactly(propuesta.id());
    }

    @Test
    @DisplayName("RF-074: quien generó no la resuelve aunque tenga los dos permisos; observada, se genera otra")
    void separacionDeFunciones() {
        Mundo m = sembrar();
        UUID ambos = perfilConRol("PROGRAMADOR");
        asignarRol(ambos, "PRESIDENTE");
        iniciarSesion(ambos);
        PropuestaMovimientoDto propuesta = servicio.generar(m.temporada());

        assertThatThrownBy(() -> servicio.resolver(propuesta.id(), new ResolverPropuestaMovimientoRequest(
                DecisionPropuestaMovimiento.VALIDADA, MOTIVO)))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(error.codigo()).isEqualTo("RF-074");
                });

        iniciarSesion(perfilConRol("PRESIDENTE"));
        servicio.resolver(propuesta.id(), new ResolverPropuestaMovimientoRequest(
                DecisionPropuestaMovimiento.OBSERVADA, "Falta revisar el adeudo del primer lugar"));
        iniciarSesion(ambos);
        PropuestaMovimientoDto segunda = servicio.generar(m.temporada());

        assertThat(segunda.id()).isNotEqualTo(propuesta.id());
        assertThat(servicio.listar(m.temporada())).extracting(PropuestaMovimientoDto::estado)
                .containsExactly(EstadoPropuestaMovimiento.PROPUESTA, EstadoPropuestaMovimiento.OBSERVADA);
    }

    @Test
    @DisplayName("RF-070, DEC-316: Segunda con un partido regular PROGRAMADO se omite con su causa; Primera sí se calcula")
    void faseRegularSinTerminar() {
        Mundo m = sembrar();
        psql("-c", """
                SET session_replication_role = replica;
                UPDATE siglim.partidos SET estado = 'PROGRAMADO' WHERE id = (
                  SELECT p.id FROM siglim.partidos p WHERE p.equipo_local_id = '%s' LIMIT 1);
                SET session_replication_role = origin;
                """.formatted(m.segunda().get(0)));
        iniciarSesion(perfilConRol("PROGRAMADOR"));

        PropuestaMovimientoDto propuesta = servicio.generar(m.temporada());

        assertThat(propuesta.movimientos()).extracting(mv -> mv.equipo().id(), MovimientoDto::tipo)
                .containsExactly(tuple(m.primera().get(2), TipoMovimiento.DESCENSO));
        assertThat(propuesta.categoriasOmitidas()).singleElement().satisfies(omitida -> {
            assertThat(omitida.categoria().nombre()).isEqualTo("Segunda " + m.sufijo());
            assertThat(omitida.codigo()).isEqualTo("RF-070");
            assertThat(omitida.motivo()).contains("1 partido de la fase regular sin resultado oficial");
        });
        assertThat(servicio.consultar(propuesta.id()).categoriasOmitidas())
                .as("se guardan con la propuesta").isEqualTo(propuesta.categoriasOmitidas());
        assertThat(jdbc.sql("""
                        SELECT (detalle->>'categoriasOmitidas')::int FROM siglim.auditoria
                         WHERE modulo = 'M-10' AND accion = 'GENERAR_PROPUESTA_MOVIMIENTO' AND entidad_id = :p
                        """).param("p", propuesta.id().toString()).query(Integer.class).single()).isEqualTo(1);
    }

    // Siembra ---------------------------------------------------------------------------------------------

    /** Temporada, categorías, grupos y equipos de la prueba, en el orden en que terminan en la tabla. */
    private record Mundo(UUID temporada, UUID parametrosVigentes, List<UUID> primera, List<UUID> segunda,
                         String sufijo) {
    }

    /**
     * Primera con 3 equipos y Segunda con 5; en cada grupo el de menor índice le gana a los demás (1-0), así
     * que el índice i termina en el lugar i + 1. Reglas vigentes (versión 2): suben 2 y baja 1.
     */
    private Mundo sembrar() {
        UUID temporada = UUID.randomUUID();
        UUID vigentes = UUID.randomUUID();
        UUID primera = UUID.randomUUID();
        UUID segunda = UUID.randomUUID();
        UUID ctPrimera = UUID.randomUUID();
        UUID ctSegunda = UUID.randomUUID();
        UUID grupoPrimera = UUID.randomUUID();
        UUID grupoSegunda = UUID.randomUUID();
        UUID cancha = UUID.randomUUID();
        String sufijo = temporada.toString().substring(0, 8);
        StringBuilder sql = new StringBuilder("SET session_replication_role = replica;\n");
        sql.append("""
                UPDATE siglim.temporadas SET estado = 'CERRADA' WHERE liga_id = '%2$s' AND estado = 'ACTIVA';
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio, estado) VALUES
                  ('%1$s', '%2$s', 'Ascensos %1$s', DATE '2032-01-01', 'ACTIVA');
                INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo) VALUES
                  ('%1$s', 1, 'Parámetros iniciales de la prueba de ascensos');
                INSERT INTO siglim.parametros_temporada (id, temporada_id, version, equipos_ascienden,
                                                         equipos_descienden, motivo) VALUES
                  ('%3$s', '%1$s', 2, 2, 1, 'Parámetros vigentes de la prueba de ascensos');
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                  SELECT '%4$s', '%2$s', 'Primera %9$s', 'LIBRE', coalesce(max(orden), 0) + 1
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden, categoria_superior_id)
                  SELECT '%5$s', '%2$s', 'Segunda %9$s', 'LIBRE', coalesce(max(orden), 0) + 1, '%4$s'
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego) VALUES
                  ('%6$s', '%1$s', '%4$s', '{7}'), ('%7$s', '%1$s', '%5$s', '{7}');
                INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES
                  ('%8$s', '%6$s', 'Único'), ('%10$s', '%7$s', 'Único');
                INSERT INTO siglim.canchas (id, liga_id, nombre, ubicacion, propietario) VALUES
                  ('%11$s', '%2$s', 'Cancha ascensos %11$s', 'UNIDAD_DEPORTIVA', 'LIGA');
                """.formatted(temporada, LIGA, vigentes, primera, segunda, ctPrimera, ctSegunda, grupoPrimera,
                sufijo, grupoSegunda, cancha));
        List<UUID> clubesSegunda = new ArrayList<>();
        List<UUID> equiposSegunda = equipos(sql, grupoSegunda, 5, "Segunda", clubesSegunda, null);
        // El tercero de Primera es del club del segundo de Segunda (RN-052: club con equipo arriba).
        List<UUID> equiposPrimera = equipos(sql, grupoPrimera, 3, "Primera", new ArrayList<>(), clubesSegunda.get(1));
        // Adeudo del primero de Segunda (RN-052).
        sql.append("""
                INSERT INTO siglim.cobros (liga_id, club_id, equipo_id, tipo, concepto, monto, fecha_limite, estado)
                VALUES ('%s', '%s', '%s', 'MANUAL', 'Cuota pendiente de la prueba', 350.00, DATE '2032-02-01',
                        'PENDIENTE');
                """.formatted(LIGA, clubesSegunda.get(0), equiposSegunda.get(0)));
        jornadaConPartidos(sql, grupoPrimera, cancha, equiposPrimera, 0);
        jornadaConPartidos(sql, grupoSegunda, cancha, equiposSegunda, 10);
        sql.append("SET session_replication_role = origin;\n");
        psql("-c", sql.toString());
        return new Mundo(temporada, vigentes, equiposPrimera, equiposSegunda, sufijo);
    }

    /**
     * Crea {@code n} equipos en el grupo, cada uno con su club, salvo el último si se da {@code clubDelUltimo}.
     */
    private static List<UUID> equipos(StringBuilder sql, UUID grupo, int n, String prefijo, List<UUID> clubes,
            UUID clubDelUltimo) {
        List<UUID> equipos = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            UUID club = i == n - 1 && clubDelUltimo != null ? clubDelUltimo : UUID.randomUUID();
            UUID equipo = UUID.randomUUID();
            if (!club.equals(clubDelUltimo)) {
                sql.append("INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES ('%1$s', '%2$s', 'Club %1$s');\n"
                        .formatted(club, LIGA));
            }
            sql.append("INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre) VALUES ('%s', '%s', '%s', '%s');\n"
                    .formatted(equipo, club, grupo, prefijo + " " + (i + 1)));
            clubes.add(club);
            equipos.add(equipo);
        }
        return equipos;
    }

    /** Todos contra todos en una jornada: el de menor índice gana 1-0, con resultado oficial vigente. */
    private static void jornadaConPartidos(StringBuilder sql, UUID grupo, UUID cancha, List<UUID> equipos,
            int diaInicial) {
        UUID jornada = UUID.randomUUID();
        sql.append("INSERT INTO siglim.jornadas (id, grupo_id, numero) VALUES ('%s', '%s', 1);\n"
                .formatted(jornada, grupo));
        int dia = diaInicial;
        for (int i = 0; i < equipos.size(); i++) {
            for (int j = i + 1; j < equipos.size(); j++) {
                UUID partido = UUID.randomUUID();
                OffsetDateTime inicio = OffsetDateTime.parse("2032-10-01T09:00:00-06:00").plusDays(dia++);
                sql.append("""
                        INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id,
                                                     inicio, fin_bloque, estado)
                        VALUES ('%1$s', '%2$s', '%3$s', '%4$s', '%5$s', '%6$s', '%7$s', 'FINALIZADO');
                        INSERT INTO siglim.resultados (partido_id, version, goles_local, goles_visitante, origen,
                                                       resolucion_id, motivo)
                        VALUES ('%1$s', 1, 1, 0, 'RESOLUCION', '%8$s', 'prueba');
                        """.formatted(partido, jornada, equipos.get(i), equipos.get(j), cancha, inicio,
                        inicio.plusHours(2), UUID.randomUUID()));
            }
        }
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

    /** Cuenta con el rol sembrado y ámbito de liga. */
    private UUID perfilConRol(String codigoRol) {
        UUID usuarioAuth = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO auth.users (id, email, aud, role)
                        VALUES (:id, :correo, 'authenticated', 'authenticated')
                        """)
                .param("id", usuarioAuth)
                .param("correo", usuarioAuth + "@prueba.mx")
                .update();
        UUID perfil = jdbc.sql("""
                        INSERT INTO siglim.perfiles (usuario_auth_id, nombre_mostrado, correo)
                        VALUES (:usuario, :nombre, :correo)
                        RETURNING id
                        """)
                .param("usuario", usuarioAuth)
                .param("nombre", codigoRol + " " + usuarioAuth)
                .param("correo", usuarioAuth + "@prueba.mx")
                .query(UUID.class)
                .single();
        asignarRol(perfil, codigoRol);
        return perfil;
    }

    private void asignarRol(UUID perfil, String codigoRol) {
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'LIGA' FROM siglim.roles r WHERE r.codigo = :rol
                        """)
                .param("perfil", perfil).param("rol", codigoRol).update();
    }
}

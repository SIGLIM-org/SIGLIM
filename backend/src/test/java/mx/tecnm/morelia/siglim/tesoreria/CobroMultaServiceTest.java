package mx.tecnm.morelia.siglim.tesoreria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.tesoreria.CobroMultaRepository.CobroDeMulta;
import mx.tecnm.morelia.siglim.tesoreria.CobroMultaRepository.Destino;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Reglas de {@link CobroMultaService} (B-23.1, RF-133). Sin Spring ni base de datos. */
class CobroMultaServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID TEMPORADA = UUID.fromString("c0000000-0000-4000-8000-000000000001");
    private static final UUID SANCION = UUID.fromString("a3000000-0000-4000-8000-000000000001");
    private static final UUID PERSONA = UUID.fromString("21000000-0000-4000-8000-000000000001");
    private static final UUID EQUIPO = UUID.fromString("44000000-0000-4000-8000-000000000001");
    private static final UUID CLUB = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID PERFIL = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final UUID COBRO = UUID.fromString("b2300000-0000-4000-8000-000000000001");
    private static final BigDecimal MONTO = new BigDecimal("750.50");
    /** 05:00 UTC del 10 de septiembre: en México todavía es el 9 (UTC-6). */
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2035-09-10T05:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate HOY_MEXICO = LocalDate.of(2035, 9, 9);

    private final CobroMultaRepository repositorio = mock(CobroMultaRepository.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final CobroMultaService servicio = new CobroMultaService(repositorio, auditoria, RELOJ, 15);

    @BeforeEach
    void iniciarSesion() {
        Instant ahora = Instant.now();
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(ahora).expiresAt(ahora.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, PERFIL));
        given(repositorio.insertar(eq(LIGA), any(), eq(PERFIL))).willReturn(COBRO);
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("RF-133: la multa a un jugador se carga al club y al equipo de su registro, PENDIENTE y con su plazo")
    void multaDeJugador() {
        given(repositorio.destinoDeJugador(LIGA, TEMPORADA, PERSONA)).willReturn(Optional.of(new Destino(CLUB, EQUIPO)));

        assertThat(servicio.generar(multa(PERSONA, null, null))).isEqualTo(COBRO);

        CobroDeMulta cobro = insertado();
        assertThat(cobro.sancionId()).isEqualTo(SANCION);
        assertThat(cobro.destino()).isEqualTo(new Destino(CLUB, EQUIPO));
        assertThat(cobro.monto()).isEqualByComparingTo(MONTO);
        assertThat(cobro.periodoInicio()).as("día de negocio en México").isEqualTo(HOY_MEXICO);
        assertThat(cobro.fechaLimite()).isEqualTo(HOY_MEXICO.plusDays(15));
        assertThat(cobro.concepto()).isEqualTo("Multa · Expediente EXP-2035-0001 · Art. 48");
    }

    @Test
    @DisplayName("RF-133: la multa a un equipo se carga a su club con el equipo")
    void multaDeEquipo() {
        given(repositorio.destinoDeEquipo(LIGA, EQUIPO)).willReturn(Optional.of(new Destino(CLUB, EQUIPO)));

        servicio.generar(multa(null, EQUIPO, null));

        assertThat(insertado().destino()).isEqualTo(new Destino(CLUB, EQUIPO));
    }

    @Test
    @DisplayName("RF-133: la multa a un club se carga al club sin equipo")
    void multaDeClub() {
        given(repositorio.destinoDeClub(LIGA, CLUB)).willReturn(Optional.of(new Destino(CLUB, null)));

        servicio.generar(multa(null, null, CLUB));

        assertThat(insertado().destino()).isEqualTo(new Destino(CLUB, null));
    }

    @Test
    @DisplayName("RF-093: el cobro se audita como GENERAR_COBRO en M-13 con la sanción, el monto y las fechas")
    void auditaElCobro() {
        given(repositorio.destinoDeJugador(LIGA, TEMPORADA, PERSONA)).willReturn(Optional.of(new Destino(CLUB, EQUIPO)));

        servicio.generar(multa(PERSONA, null, null));

        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(evento.capture());
        assertThat(evento.getValue().modulo()).isEqualTo("M-13");
        assertThat(evento.getValue().accion()).isEqualTo("GENERAR_COBRO");
        assertThat(evento.getValue().entidad()).isEqualTo("cobros");
        assertThat(evento.getValue().entidadId()).isEqualTo(COBRO.toString());
        assertThat(evento.getValue().motivo()).isEqualTo(CobroMultaService.MOTIVO);
        assertThat(evento.getValue().detalle())
                .containsEntry("sancionId", SANCION.toString())
                .containsEntry("clubId", CLUB.toString())
                .containsEntry("equipoId", EQUIPO.toString())
                .containsEntry("tipo", "MULTA")
                .containsEntry("monto", MONTO)
                .containsEntry("periodoInicio", "2035-09-09")
                .containsEntry("fechaLimite", "2035-09-24")
                .containsEntry("estado", "PENDIENTE")
                .doesNotContainKey("personaId");
    }

    @Test
    @DisplayName("RF-133: un jugador sin registro en la temporada no tiene club al que cargar: 422 y nada se escribe")
    void jugadorSinRegistro() {
        given(repositorio.destinoDeJugador(LIGA, TEMPORADA, PERSONA)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.generar(multa(PERSONA, null, null)))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.codigo()).isEqualTo("RF-133");
                    assertThat(error.estado()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
                });
        verify(repositorio, never()).insertar(any(), any(), any());
        verify(auditoria, never()).registrar(any());
    }

    @Test
    @DisplayName("RF-133: el concepto no pasa de 200 caracteres")
    void conceptoRecortado() {
        MultaSancionada larga = new MultaSancionada(LIGA, TEMPORADA, SANCION, "EXP-2035-0001", "9".repeat(250),
                null, null, CLUB, MONTO);

        assertThat(CobroMultaService.concepto(larga)).hasSize(200).endsWith("…");
    }

    @Test
    @DisplayName("Configuración: el plazo de pago no puede ser negativo")
    void plazoNegativo() {
        assertThatThrownBy(() -> new CobroMultaService(repositorio, auditoria, RELOJ, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private CobroDeMulta insertado() {
        ArgumentCaptor<CobroDeMulta> cobro = ArgumentCaptor.forClass(CobroDeMulta.class);
        verify(repositorio).insertar(eq(LIGA), cobro.capture(), eq(PERFIL));
        return cobro.getValue();
    }

    private static MultaSancionada multa(UUID persona, UUID equipo, UUID club) {
        return new MultaSancionada(LIGA, TEMPORADA, SANCION, "EXP-2035-0001", "48", persona, equipo, club, MONTO);
    }
}

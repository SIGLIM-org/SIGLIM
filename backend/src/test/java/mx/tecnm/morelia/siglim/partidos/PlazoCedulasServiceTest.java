package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.EjecutorSistema;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.partidos.CedulaRepository.CedulaPlazoVencidoFila;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaPlazoVencido;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** Reglas de {@link PlazoCedulasService} (H-17.2). Sin Spring ni base de datos; el reloj es fijo. */
class PlazoCedulasServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final OffsetDateTime AHORA = OffsetDateTime.parse("2031-03-12T10:30:00Z");
    private static final CedulaPlazoVencidoFila PRIMERA = new CedulaPlazoVencidoFila(UUID.randomUUID(),
            UUID.randomUUID(), AHORA.minusMinutes(3));
    private static final CedulaPlazoVencidoFila SEGUNDA = new CedulaPlazoVencidoFila(UUID.randomUUID(),
            UUID.randomUUID(), AHORA.minusDays(2));

    private final CedulaRepository cedulas = mock(CedulaRepository.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final MotivoOperacion motivoOperacion = mock(MotivoOperacion.class);
    private final ApplicationEventPublisher eventos = mock(ApplicationEventPublisher.class);
    private final PlatformTransactionManager transacciones = mock(PlatformTransactionManager.class);
    private final ListAppender<ILoggingEvent> bitacora = new ListAppender<>();
    private final Logger registrador = (Logger) LoggerFactory.getLogger(PlazoCedulasService.class);

    @BeforeEach
    void preparar() {
        given(transacciones.getTransaction(any())).willReturn(new SimpleTransactionStatus());
        bitacora.start();
        registrador.addAppender(bitacora);
    }

    @AfterEach
    void cerrar() {
        registrador.detachAppender(bitacora);
        SecurityContextHolder.clearContext();
    }

    private PlazoCedulasService servicio(boolean habilitada) {
        return new PlazoCedulasService(cedulas, auditoria, motivoOperacion, eventos, new EjecutorSistema(),
                transacciones, Clock.fixed(AHORA.toInstant(), ZoneOffset.UTC),
                new SiglimPropiedades(null, null, null, LIGA), habilitada);
    }

    @Test
    @DisplayName("H-17.2 · DEC-229: fija el motivo antes del UPDATE y audita y publica una vez por cédula marcada")
    void auditaYPublicaPorCedula() {
        given(cedulas.marcarVencidas(LIGA, AHORA)).willReturn(List.of(PRIMERA, SEGUNDA));

        assertThat(servicio(true).marcarVencidas()).isEqualTo(2);

        InOrder orden = inOrder(motivoOperacion, cedulas, auditoria);
        orden.verify(motivoOperacion).fijar(PlazoCedulasService.MOTIVO);
        orden.verify(cedulas).marcarVencidas(LIGA, AHORA);
        orden.verify(auditoria, times(2)).registrar(any());

        ArgumentCaptor<EventoAuditoria> auditados = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria, times(2)).registrar(auditados.capture());
        EventoAuditoria primero = auditados.getAllValues().getFirst();
        assertThat(primero.ligaId()).isEqualTo(LIGA);
        assertThat(primero.modulo()).isEqualTo("M-08");
        assertThat(primero.accion()).isEqualTo("MARCAR_PLAZO_VENCIDO");
        assertThat(primero.entidad()).isEqualTo("cedulas");
        assertThat(primero.entidadId()).isEqualTo(PRIMERA.id().toString());
        assertThat(primero.motivo()).isEqualTo("vencimiento automático del plazo de validación");
        assertThat(primero.detalle()).containsExactly(
                entry("partidoId", PRIMERA.partidoId().toString()),
                entry("plazoVenceEn", PRIMERA.plazoVenceEn().toString()),
                entry("plazoVencido", true));
        assertThat(auditados.getAllValues().get(1).entidadId()).isEqualTo(SEGUNDA.id().toString());

        ArgumentCaptor<CedulaPlazoVencido> publicados = ArgumentCaptor.forClass(CedulaPlazoVencido.class);
        verify(eventos, times(2)).publishEvent(publicados.capture());
        assertThat(publicados.getAllValues()).containsExactly(
                new CedulaPlazoVencido(LIGA, PRIMERA.id(), PRIMERA.partidoId(), PRIMERA.plazoVenceEn()),
                new CedulaPlazoVencido(LIGA, SEGUNDA.id(), SEGUNDA.partidoId(), SEGUNDA.plazoVenceEn()));
        assertThat(bitacora.list).singleElement().satisfies(evento -> {
            assertThat(evento.getLevel()).isEqualTo(Level.INFO);
            assertThat(evento.getFormattedMessage()).startsWith("Plazo de cédulas: 2 cédula(s)");
        });
    }

    @Test
    @DisplayName("ADR-0009 §4: marca como el perfil Sistema y retira la sesión al terminar")
    void ejecutaComoSistema() {
        AtomicReference<UUID> perfilDuranteElCambio = new AtomicReference<>();
        given(cedulas.marcarVencidas(LIGA, AHORA)).willAnswer(invocacion -> {
            perfilDuranteElCambio.set(UsuarioActual.idRequerido());
            return List.of(PRIMERA);
        });

        servicio(true).marcarVencidas();

        assertThat(perfilDuranteElCambio.get()).isEqualTo(EjecutorSistema.PERFIL_SISTEMA);
        assertThat(UsuarioActual.perfilId()).isEmpty();
    }

    @Test
    @DisplayName("H-17.2 · ADR-0009 §2: sin cédulas por marcar no audita, no publica ni escribe en la bitácora")
    void sinCambios() {
        given(cedulas.marcarVencidas(LIGA, AHORA)).willReturn(List.of());

        assertThat(servicio(true).marcarVencidas()).isZero();

        verifyNoInteractions(auditoria, eventos);
        assertThat(bitacora.list).isEmpty();
    }

    @Test
    @DisplayName("RNF-015: si la auditoría falla, la transacción se revierte y no se publica nada")
    void fallaRevierte() {
        given(cedulas.marcarVencidas(LIGA, AHORA)).willReturn(List.of(PRIMERA));
        willThrow(new IllegalStateException("auditoría caída")).given(auditoria).registrar(any());

        assertThatThrownBy(() -> servicio(true).marcarVencidas()).hasMessage("auditoría caída");

        verify(transacciones).rollback(any());
        verify(transacciones, never()).commit(any());
        verify(eventos, never()).publishEvent(any());
        assertThat(UsuarioActual.perfilId()).isEmpty();
    }

    @Test
    @DisplayName("ADR-0009 §6: un error del repositorio no se propaga ni con el cron ni al arrancar; queda como ERROR")
    void erroresNoSePropagan() {
        given(cedulas.marcarVencidas(LIGA, AHORA)).willThrow(new IllegalStateException("base de datos caída"));
        PlazoCedulasService tarea = servicio(true);

        tarea.ejecutarProgramada();
        tarea.ejecutarAlArrancar();

        verify(cedulas, times(2)).marcarVencidas(LIGA, AHORA);
        assertThat(bitacora.list).hasSize(2).allSatisfy(evento -> assertThat(evento.getLevel()).isEqualTo(Level.ERROR));
        assertThat(UsuarioActual.perfilId()).isEmpty();
    }

    @Test
    @DisplayName("DEC-227: con habilitada=false no corre ni con el cron ni al arrancar")
    void deshabilitadaNoCorre() {
        PlazoCedulasService tarea = servicio(false);

        tarea.ejecutarProgramada();
        tarea.ejecutarAlArrancar();

        verifyNoInteractions(cedulas, auditoria, eventos, transacciones);
    }
}

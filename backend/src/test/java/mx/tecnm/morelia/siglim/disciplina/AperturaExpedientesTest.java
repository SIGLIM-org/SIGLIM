package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.disciplina.AperturaExpedientes.ExpedienteAbierto;
import mx.tecnm.morelia.siglim.disciplina.AperturaExpedientesRepository.IncidenciaQueAbre;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaAprobada;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.context.event.EventListener;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Reglas de {@link AperturaExpedientes} (H-27.1). Sin Spring ni base de datos. */
class AperturaExpedientesTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID PERFIL = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final UUID CEDULA = UUID.fromString("c0000000-0000-4000-8000-000000000001");
    private static final UUID PARTIDO = UUID.fromString("c0000000-0000-4000-8000-000000000002");
    private static final UUID RESULTADO = UUID.fromString("c0000000-0000-4000-8000-000000000003");
    private static final UUID TEMPORADA = UUID.fromString("c0000000-0000-4000-8000-000000000004");
    private static final UUID INCIDENCIA_1 = UUID.fromString("d0000000-0000-4000-8000-000000000001");
    private static final UUID INCIDENCIA_2 = UUID.fromString("d0000000-0000-4000-8000-000000000002");
    private static final UUID EXPEDIENTE_1 = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    private static final UUID EXPEDIENTE_2 = UUID.fromString("e0000000-0000-4000-8000-000000000002");
    private static final CedulaAprobada EVENTO = new CedulaAprobada(LIGA, CEDULA, PARTIDO, RESULTADO, false);

    private final AperturaExpedientesRepository expedientes = mock(AperturaExpedientesRepository.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final MotivoOperacion motivoOperacion = mock(MotivoOperacion.class);
    private final Iterator<UUID> ids = List.of(EXPEDIENTE_1, EXPEDIENTE_2).iterator();
    private final AperturaExpedientes oyente =
            new AperturaExpedientes(expedientes, auditoria, motivoOperacion, ids::next);

    @BeforeEach
    void iniciarSesion() {
        Instant ahora = Instant.now();
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(ahora).expiresAt(ahora.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, PERFIL));
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("RF-057 · RN-046: abre un expediente ABIERTO por incidencia que lo pide, con folio consecutivo")
    void abrePorCadaIncidencia() {
        given(expedientes.incidenciasQueAbren(LIGA, CEDULA)).willReturn(List.of(
                incidencia(INCIDENCIA_1, "EXPULSION", 2), incidencia(INCIDENCIA_2, "RINA", 3)));
        given(expedientes.siguienteConsecutivo(LIGA, "EXP-2035-")).willReturn(7, 8);

        List<ExpedienteAbierto> abiertos = oyente.alAprobarCedula(EVENTO);

        assertThat(abiertos).containsExactly(new ExpedienteAbierto(EXPEDIENTE_1, "EXP-2035-0007", INCIDENCIA_1),
                new ExpedienteAbierto(EXPEDIENTE_2, "EXP-2035-0008", INCIDENCIA_2));
        InOrder orden = Mockito.inOrder(motivoOperacion, expedientes);
        orden.verify(motivoOperacion).fijar(AperturaExpedientes.MOTIVO);
        orden.verify(expedientes).insertar(EXPEDIENTE_1, LIGA, TEMPORADA, "EXP-2035-0007", INCIDENCIA_1,
                "Descripción de " + INCIDENCIA_1, PERFIL);
        orden.verify(expedientes).insertar(EXPEDIENTE_2, LIGA, TEMPORADA, "EXP-2035-0008", INCIDENCIA_2,
                "Descripción de " + INCIDENCIA_2, PERFIL);
    }

    @Test
    @DisplayName("RF-093 · RF-058: audita ABRIR_EXPEDIENTE con folio, incidencia, cédula, tipo y número de involucrados, sin la descripción")
    void auditaLaApertura() {
        given(expedientes.incidenciasQueAbren(LIGA, CEDULA)).willReturn(List.of(incidencia(INCIDENCIA_1, "EXPULSION", 2)));
        given(expedientes.siguienteConsecutivo(LIGA, "EXP-2035-")).willReturn(1);

        oyente.alAprobarCedula(EVENTO);

        ArgumentCaptor<EventoAuditoria> captura = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(captura.capture());
        EventoAuditoria auditada = captura.getValue();
        assertThat(auditada.ligaId()).isEqualTo(LIGA);
        assertThat(auditada.modulo()).isEqualTo("M-09");
        assertThat(auditada.accion()).isEqualTo("ABRIR_EXPEDIENTE");
        assertThat(auditada.entidad()).isEqualTo("expedientes");
        assertThat(auditada.entidadId()).isEqualTo(EXPEDIENTE_1.toString());
        assertThat(auditada.motivo()).isEqualTo(AperturaExpedientes.MOTIVO);
        assertThat(auditada.detalle()).containsEntry("folio", "EXP-2035-0001")
                .containsEntry("origen", "INCIDENCIA")
                .containsEntry("incidenciaId", INCIDENCIA_1.toString())
                .containsEntry("cedulaId", CEDULA.toString())
                .containsEntry("partidoId", PARTIDO.toString())
                .containsEntry("tipoIncidencia", "EXPULSION")
                .containsEntry("involucrados", 2L)
                .doesNotContainKey("descripcion");
    }

    @Test
    @DisplayName("RN-046: sin incidencias que abran expediente no se escribe nada ni se cambia el motivo")
    void sinIncidenciasNoAbre() {
        given(expedientes.incidenciasQueAbren(LIGA, CEDULA)).willReturn(List.of());

        assertThat(oyente.alAprobarCedula(EVENTO)).isEmpty();

        verify(expedientes, never()).siguienteConsecutivo(any(), anyString());
        verify(expedientes, never()).insertar(any(), any(), any(), anyString(), any(), anyString(), any());
        verifyNoInteractions(auditoria, motivoOperacion);
    }

    @Test
    @DisplayName("RNF-004: si falla la apertura, el error sale para revertir la aprobación")
    void unErrorSePropaga() {
        given(expedientes.incidenciasQueAbren(LIGA, CEDULA)).willReturn(List.of(incidencia(INCIDENCIA_1, "EXPULSION", 1)));
        given(expedientes.siguienteConsecutivo(LIGA, "EXP-2035-")).willThrow(new IllegalStateException("sin conexión"));

        assertThatThrownBy(() -> oyente.alAprobarCedula(EVENTO)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("ADR-0006: escucha CedulaAprobada en la transacción de la aprobación (MANDATORY)")
    void oyenteEnLaMismaTransaccion() throws NoSuchMethodException {
        Method metodo = AperturaExpedientes.class.getMethod("alAprobarCedula", CedulaAprobada.class);

        assertThat(metodo.getAnnotation(EventListener.class)).isNotNull();
        assertThat(metodo.getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.MANDATORY);
    }

    private static IncidenciaQueAbre incidencia(UUID id, String tipo, long involucrados) {
        return new IncidenciaQueAbre(id, "Descripción de " + id, tipo, TEMPORADA, 2035, involucrados);
    }
}

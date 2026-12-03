package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.competencias.AvanceLiguillaRepository.FaseBloqueada;
import mx.tecnm.morelia.siglim.competencias.AvanceLiguillaRepository.LlaveBloqueada;
import mx.tecnm.morelia.siglim.competencias.AvanceLiguillaRepository.PartidoDeLlave;
import mx.tecnm.morelia.siglim.competencias.AvanceLlave.Marcador;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaAprobada;
import mx.tecnm.morelia.siglim.partidos.eventos.ResultadoCorregido;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

/**
 * Avance de la liguilla al aprobar la cédula y al corregir el resultado (B-25.2, DEC-297, DEC-298).
 *
 * <p>Liguilla de 4: semifinal 1 (siembra 1 vs 4) y semifinal 2 (2 vs 3) avanzan a la final.
 *
 * <p>Refs: B-25.2, RF-079, RF-080, RF-081, RF-093, DEC-293, DEC-297, DEC-298
 */
class AvanceLiguillaServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID FASE = UUID.fromString("f0000000-0000-4000-8000-000000000001");
    private static final UUID GRUPO = UUID.fromString("90000000-0000-4000-8000-000000000001");
    private static final UUID SEMI = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID FINAL = UUID.fromString("10000000-0000-4000-8000-000000000003");
    private static final UUID PARTIDO = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID RESULTADO = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final UUID UNO = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID DOS = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final UUID TRES = UUID.fromString("00000000-0000-4000-8000-000000000003");
    private static final UUID CUATRO = UUID.fromString("00000000-0000-4000-8000-000000000004");
    private static final Map<UUID, Integer> SIEMBRAS = Map.of(UNO, 1, DOS, 2, TRES, 3, CUATRO, 4);
    private static final FaseBloqueada FASE_EN_JUEGO = new FaseBloqueada(FASE, GRUPO, "EN_JUEGO", null, null);

    private final AvanceLiguillaRepository avances = mock(AvanceLiguillaRepository.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final AvanceLiguillaService servicio = new AvanceLiguillaService(avances, auditoria);

    private static CedulaAprobada aprobada() {
        return new CedulaAprobada(LIGA, UUID.randomUUID(), PARTIDO, RESULTADO, false);
    }

    private static ResultadoCorregido corregido() {
        return new ResultadoCorregido(LIGA, PARTIDO, RESULTADO);
    }

    /** Semifinal 1 (1 vs 4) con su partido, ganador opcional y la final con los equipos dados. */
    private void semifinal(UUID ganador, Marcador marcador, UUID finalA, UUID finalB) {
        given(avances.partidoDeLlave(LIGA, PARTIDO))
                .willReturn(Optional.of(new PartidoDeLlave(PARTIDO, SEMI, FASE, UNO, CUATRO)));
        given(avances.bloquearFase(FASE)).willReturn(FASE_EN_JUEGO);
        given(avances.bloquearLlave(SEMI)).willReturn(new LlaveBloqueada(SEMI, FASE, 1, 1, UNO, CUATRO, ganador, FINAL));
        given(avances.bloquearLlave(FINAL)).willReturn(new LlaveBloqueada(FINAL, FASE, 2, 1, finalA, finalB, null, null));
        given(avances.resultadoVigente(PARTIDO)).willReturn(Optional.of(marcador));
        given(avances.siembras(FASE)).willReturn(SIEMBRAS);
    }

    /** La final (A = 2, B = 3) con su partido y ganador opcional. */
    private void finalDe(UUID ganador, Marcador marcador) {
        given(avances.partidoDeLlave(LIGA, PARTIDO))
                .willReturn(Optional.of(new PartidoDeLlave(PARTIDO, FINAL, FASE, DOS, TRES)));
        given(avances.bloquearFase(FASE)).willReturn(FASE_EN_JUEGO);
        given(avances.bloquearLlave(FINAL)).willReturn(new LlaveBloqueada(FINAL, FASE, 2, 1, DOS, TRES, ganador, null));
        given(avances.resultadoVigente(PARTIDO)).willReturn(Optional.of(marcador));
    }

    private List<EventoAuditoria> auditados(int veces) {
        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria, times(veces)).registrar(evento.capture());
        return evento.getAllValues();
    }

    // ── Aprobación de la cédula (DEC-297) ───────────────────────────────────────────────────────

    @Test
    @DisplayName("DEC-297: un partido sin llave (fase regular) se ignora")
    void partidoSinLlave() {
        given(avances.partidoDeLlave(LIGA, PARTIDO)).willReturn(Optional.empty());

        servicio.alAprobarCedula(aprobada());
        servicio.alCorregirResultado(corregido());

        verify(avances, never()).bloquearFase(any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RF-079 · RF-080: gana por goles y queda provisional en A de la final vacía; audita AVANZAR_LLAVE")
    void avanzaPorGoles() {
        semifinal(null, new Marcador(2, 0, null, null), null, null);

        servicio.alAprobarCedula(aprobada());

        verify(avances).fijarGanador(SEMI, UNO);
        verify(avances).fijarEquipos(FINAL, UNO, null);
        verify(avances, never()).concluir(any(), any(), any());
        EventoAuditoria evento = auditados(1).getFirst();
        assertThat(evento.modulo()).isEqualTo("M-10");
        assertThat(evento.accion()).isEqualTo("AVANZAR_LLAVE");
        assertThat(evento.entidad()).isEqualTo("llaves");
        assertThat(evento.entidadId()).isEqualTo(SEMI.toString());
        assertThat(evento.motivo()).isNull();
        assertThat(evento.detalle()).containsExactly(Map.entry("faseId", FASE.toString()), Map.entry("ronda", 1),
                Map.entry("orden", 1), Map.entry("partidoId", PARTIDO.toString()),
                Map.entry("ganadorId", UNO.toString()), Map.entry("porPenales", false),
                Map.entry("siguienteLlaveId", FINAL.toString()));
    }

    @Test
    @DisplayName("DEC-293 · DEC-297: gana por penales y, con el otro finalista ya en A, se ordena por siembra")
    void avanzaPorPenalesYReordena() {
        // 3 llegó primero a la final (provisional en A); 4 gana por penales: 3 sigue en A por siembra.
        semifinal(null, new Marcador(1, 1, 3, 4), TRES, null);

        servicio.alAprobarCedula(aprobada());

        verify(avances).fijarGanador(SEMI, CUATRO);
        verify(avances).fijarEquipos(FINAL, TRES, CUATRO);
        assertThat(auditados(1).getFirst().detalle()).containsEntry("porPenales", true);
    }

    @Test
    @DisplayName("DEC-293: el mejor sembrado pasa a A (local) aunque llegue segundo a la final")
    void mejorSembradoPasaAA() {
        semifinal(null, new Marcador(3, 1, null, null), TRES, null);

        servicio.alAprobarCedula(aprobada());

        verify(avances).fijarEquipos(FINAL, UNO, TRES);
    }

    @Test
    @DisplayName("RF-081: la final registra campeón y subcampeón, concluye la fase y audita CONCLUIR_FASE")
    void concluyeConLaFinal() {
        finalDe(null, new Marcador(0, 1, null, null));

        servicio.alAprobarCedula(aprobada());

        verify(avances).fijarGanador(FINAL, TRES);
        verify(avances).concluir(FASE, TRES, DOS);
        verify(avances, never()).fijarEquipos(any(), any(), any());
        List<EventoAuditoria> eventos = auditados(2);
        assertThat(eventos.getFirst().accion()).isEqualTo("AVANZAR_LLAVE");
        assertThat(eventos.getFirst().detalle()).containsEntry("siguienteLlaveId", null);
        EventoAuditoria concluir = eventos.get(1);
        assertThat(concluir.accion()).isEqualTo("CONCLUIR_FASE");
        assertThat(concluir.entidad()).isEqualTo("fases");
        assertThat(concluir.entidadId()).isEqualTo(FASE.toString());
        assertThat(concluir.detalle()).containsExactly(Map.entry("grupoId", GRUPO.toString()),
                Map.entry("campeonId", TRES.toString()), Map.entry("subcampeonId", DOS.toString()));
    }

    // ── Corrección por resolución (DEC-298) ─────────────────────────────────────────────────────

    @Test
    @DisplayName("DEC-298: una corrección que no cambia el ganador no escribe ni audita")
    void correccionSinCambio() {
        semifinal(UNO, new Marcador(3, 0, null, null), UNO, null);

        servicio.alCorregirResultado(corregido());

        verify(avances, never()).fijarGanador(any(), any());
        verify(avances, never()).fijarEquipos(any(), any(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("DEC-298: una llave sin ganador no tiene avance que corregir")
    void correccionSinGanador() {
        semifinal(null, new Marcador(0, 1, null, null), null, null);

        servicio.alCorregirResultado(corregido());

        verify(avances, never()).fijarGanador(any(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("DEC-298: si cambia el ganador y la final no tiene partido, recalcula y reordena por siembra")
    void correccionRecalcula() {
        // 1 había avanzado y estaba en A con 3 en B; la corrección da la llave a 4: 3 pasa a A.
        semifinal(UNO, new Marcador(0, 2, null, null), UNO, TRES);

        servicio.alCorregirResultado(corregido());

        verify(avances).fijarGanador(SEMI, CUATRO);
        verify(avances).fijarEquipos(FINAL, TRES, CUATRO);
        EventoAuditoria evento = auditados(1).getFirst();
        assertThat(evento.accion()).isEqualTo("CORREGIR_AVANCE");
        assertThat(evento.entidadId()).isEqualTo(SEMI.toString());
        assertThat(evento.detalle()).containsExactly(Map.entry("faseId", FASE.toString()),
                Map.entry("partidoId", PARTIDO.toString()), Map.entry("ganadorAnteriorId", UNO.toString()),
                Map.entry("ganadorNuevoId", CUATRO.toString()), Map.entry("siguienteLlaveId", FINAL.toString()));
    }

    @Test
    @DisplayName("RF-080 · DEC-298: si la final ya tiene partido, responde 409 RF-080 y no escribe")
    void correccionConPartidoEnLaSiguiente() {
        semifinal(UNO, new Marcador(0, 2, null, null), UNO, TRES);
        given(avances.tienePartidoActivo(FINAL)).willReturn(true);

        assertThatThrownBy(() -> servicio.alCorregirResultado(corregido()))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.codigo()).isEqualTo("RF-080");
                    assertThat(error.getMessage()).isEqualTo(
                            "La siguiente ronda ya tiene partido: cancélalo antes de corregir este resultado.");
                });
        verify(avances, never()).fijarGanador(any(), any());
        verify(avances, never()).fijarEquipos(any(), any(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RF-081 · DEC-298: corregir la final intercambia campeón y subcampeón")
    void correccionDeLaFinal() {
        finalDe(TRES, new Marcador(2, 2, 5, 3));

        servicio.alCorregirResultado(corregido());

        verify(avances).fijarGanador(FINAL, DOS);
        verify(avances).concluir(FASE, DOS, TRES);
        EventoAuditoria evento = auditados(1).getFirst();
        assertThat(evento.accion()).isEqualTo("CORREGIR_AVANCE");
        assertThat(evento.detalle()).containsEntry("siguienteLlaveId", null)
                .containsEntry("ganadorNuevoId", DOS.toString());
    }
}

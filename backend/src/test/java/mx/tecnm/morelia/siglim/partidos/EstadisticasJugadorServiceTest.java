package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesRepository.GrupoTabla;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Reglas de {@link EstadisticasJugadorService} (B-17.1) sin Spring ni base de datos. */
class EstadisticasJugadorServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID GRUPO = UUID.randomUUID();
    private static final AlcanceAutorizacion CLUB = new AlcanceAutorizacion(false, Set.of(UUID.randomUUID()), false);

    private final EstadisticasJugadorRepository estadisticas = mock(EstadisticasJugadorRepository.class);
    private final TablaPosicionesRepository grupos = mock(TablaPosicionesRepository.class);
    private final Autorizacion autorizacion = mock(Autorizacion.class);
    private final EstadisticasJugadorService servicio = new EstadisticasJugadorService(estadisticas, grupos,
            autorizacion, new SiglimPropiedades(null, null, null, LIGA));

    @ParameterizedTest(name = "pagina={0}, tamano={1}")
    @CsvSource({"-1, 20", "0, 0", "0, 101"})
    @DisplayName("Convenciones §4: una página o un tamaño fuera de rango responde 400 VALIDACION antes de revisar el permiso")
    void paginaInvalida(int pagina, int tamano) {
        assertThatThrownBy(() -> servicio.listar(GRUPO, pagina, tamano)).isInstanceOf(ReglaNegocioException.class)
                .satisfies(e -> assertThat(((ReglaNegocioException) e).codigo()).isEqualTo("VALIDACION"));
        verifyNoInteractions(autorizacion, estadisticas, grupos);
    }

    @Test
    @DisplayName("VAL-015: sin el permiso, el 403 de la autorización sale antes de buscar el grupo")
    void sinPermiso() {
        given(autorizacion.alcance(EstadisticasJugadorService.CONSULTAR))
                .willThrow(ReglaNegocioException.prohibida("VAL-015", "Sin permiso."));

        assertThatThrownBy(() -> servicio.listar(GRUPO, 0, 20)).isInstanceOf(ReglaNegocioException.class);
        verifyNoInteractions(grupos, estadisticas);
    }

    @Test
    @DisplayName("VAL-024: un grupo fuera del ámbito responde 404 y no se calculan estadísticas")
    void grupoFueraDeAmbito() {
        given(autorizacion.alcance(EstadisticasJugadorService.CONSULTAR)).willReturn(CLUB);
        given(grupos.buscarVisible(LIGA, GRUPO, CLUB)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.listar(GRUPO, 0, 20)).isInstanceOf(RecursoNoEncontradoException.class);
        verify(estadisticas, never()).listar(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("ADR-0007: la lista y el total usan el mismo ámbito de la sesión")
    void listaConAmbito() {
        EstadisticaJugadorDto ana = new EstadisticaJugadorDto(UUID.randomUUID(), UUID.randomUUID(), "Ana",
                new ReferenciaDto(UUID.randomUUID(), "Halcones"), 1, 2, 0, 1, 0);
        given(autorizacion.alcance(EstadisticasJugadorService.CONSULTAR)).willReturn(CLUB);
        given(grupos.buscarVisible(LIGA, GRUPO, CLUB)).willReturn(Optional.of(new GrupoTabla(
                new ReferenciaDto(GRUPO, "A"), new ReferenciaDto(UUID.randomUUID(), "2032"),
                new ReferenciaDto(UUID.randomUUID(), "Libre"))));
        given(estadisticas.listar(LIGA, GRUPO, CLUB, 1, 10)).willReturn(List.of(ana));
        given(estadisticas.contar(LIGA, GRUPO, CLUB)).willReturn(11L);

        Pagina<EstadisticaJugadorDto> pagina = servicio.listar(GRUPO, 1, 10);

        assertThat(pagina.contenido()).containsExactly(ana);
        assertThat(pagina.totalElementos()).isEqualTo(11);
        assertThat(pagina.totalPaginas()).isEqualTo(2);
    }
}

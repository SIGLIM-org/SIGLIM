package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.AlmacenamientoDocumentos;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.ArchivoAlmacenado;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.CarpetaDocumento;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.ClaveDocumento;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.EnlaceTemporal;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ArchivoRechazadoException;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.EvidenciaDto.PerfilDto;
import mx.tecnm.morelia.siglim.disciplina.EvidenciasExpedienteRepository.EvidenciaAlmacenada;
import mx.tecnm.morelia.siglim.disciplina.EvidenciasExpedienteRepository.ExpedienteDeEvidencias;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.unit.DataSize;

/** Evidencias de un expediente (RF-059, B-18.1), sin Spring ni BD. */
class EvidenciasExpedienteServiceTest {

    private static final String RESOLVER = "disciplina.expediente:RESOLVER";
    private static final String CONSULTAR = "disciplina.expediente:CONSULTAR";
    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID EXPEDIENTE = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    private static final UUID EVIDENCIA = UUID.fromString("d0000000-0000-4000-8000-000000000001");
    private static final UUID PERFIL = UUID.fromString("55555555-5555-4555-8555-555555555555");
    private static final long TIPO_EVIDENCIA = 9;
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 'J', 'F'};
    private static final String CLAVE = "liga/" + LIGA + "/evidencias/" + EXPEDIENTE + "/nueva.jpg";
    private static final ArchivoAlmacenado GUARDADO = new ArchivoAlmacenado("siglim-documentos-prueba", CLAVE,
            "https://siglim-documentos-prueba.s3.us-east-2.amazonaws.com/" + CLAVE, "image/jpeg", JPEG.length,
            "a".repeat(64));
    private static final EvidenciaDto DTO = new EvidenciaDto(EVIDENCIA, EXPEDIENTE, "image/jpeg", JPEG.length,
            new PerfilDto(PERFIL, "Comisión"), OffsetDateTime.parse("2026-11-30T12:00:00-06:00"));

    private final EvidenciasExpedienteRepository repositorio = mock(EvidenciasExpedienteRepository.class);
    private final AlmacenamientoDocumentos almacenamiento = mock(AlmacenamientoDocumentos.class);
    private final Autorizacion autorizacion = mock(Autorizacion.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final EvidenciasExpedienteService servicio = new EvidenciasExpedienteService(repositorio, almacenamiento,
            autorizacion, auditoria, propiedades());

    @BeforeEach
    void preparar() {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(java.time.Instant.now())
                .expiresAt(java.time.Instant.now().plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, PERFIL));
        given(repositorio.bloquearExpediente(LIGA, EXPEDIENTE))
                .willReturn(Optional.of(expediente(EstadoExpediente.ABIERTO, EstadoTemporada.ACTIVA)));
        given(repositorio.buscarExpediente(LIGA, EXPEDIENTE))
                .willReturn(Optional.of(expediente(EstadoExpediente.ABIERTO, EstadoTemporada.ACTIVA)));
        given(repositorio.tipoEvidencia()).willReturn(TIPO_EVIDENCIA);
        given(repositorio.buscarEvidencia(eq(LIGA), eq(EXPEDIENTE), any()))
                .willReturn(Optional.of(new EvidenciaAlmacenada(DTO, GUARDADO.s3Bucket(), GUARDADO.s3Clave())));
        given(almacenamiento.guardar(any(), any())).willReturn(GUARDADO);
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("RF-059: la Comisión carga una evidencia en la carpeta evidencias del expediente y se audita sin datos de S3")
    void carga() {
        EvidenciaDto cargada = servicio.cargar(EXPEDIENTE, JPEG);

        assertThat(cargada).isEqualTo(DTO);
        verify(autorizacion).exigir(RESOLVER, ObjetivoAutorizacion.deLiga());
        ArgumentCaptor<ClaveDocumento> clave = ArgumentCaptor.forClass(ClaveDocumento.class);
        verify(almacenamiento).guardar(clave.capture(), eq(JPEG));
        assertThat(clave.getValue().ligaId()).isEqualTo(LIGA);
        assertThat(clave.getValue().carpeta()).isEqualTo(CarpetaDocumento.EVIDENCIAS);
        assertThat(clave.getValue().entidadId()).isEqualTo(EXPEDIENTE);
        verify(repositorio).insertar(clave.getValue().documentoId(), TIPO_EVIDENCIA, EXPEDIENTE, GUARDADO, PERFIL);

        EventoAuditoria evento = auditado();
        assertThat(evento.modulo()).isEqualTo("M-09");
        assertThat(evento.accion()).isEqualTo("CARGAR_EVIDENCIA");
        assertThat(evento.entidad()).isEqualTo("documentos");
        assertThat(evento.entidadId()).isEqualTo(clave.getValue().documentoId().toString());
        assertThat(evento.detalle()).containsEntry("expedienteId", EXPEDIENTE.toString())
                .containsEntry("tipoMime", "image/jpeg").containsEntry("tamanoBytes", JPEG.length);
        assertThat(String.valueOf(evento.detalle())).doesNotContain("amazonaws", CLAVE, "a".repeat(64), "s3");
    }

    @Test
    @DisplayName("VAL-015: sin disciplina.expediente:RESOLVER responde 403 sin leer el expediente ni subir nada")
    void sinPermiso() {
        willThrow(Autorizacion.sinPermiso()).given(autorizacion).exigir(RESOLVER, ObjetivoAutorizacion.deLiga());

        assertThatThrownBy(() -> servicio.cargar(EXPEDIENTE, JPEG))
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error -> assertThat(error.codigo()).isEqualTo(ErroresTecnicos.SIN_PERMISO));
        verifyNoInteractions(repositorio, almacenamiento, auditoria);
    }

    @Test
    @DisplayName("RF-059: sin archivo responde 400 VALIDACION después del permiso")
    void sinArchivo() {
        assertThatThrownBy(() -> servicio.cargar(EXPEDIENTE, null))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(error.codigo()).isEqualTo(ErroresTecnicos.VALIDACION);
                });
        verify(autorizacion).exigir(RESOLVER, ObjetivoAutorizacion.deLiga());
        verifyNoInteractions(repositorio, almacenamiento, auditoria);
    }

    @Test
    @DisplayName("VAL-024: un expediente inexistente o de otra liga responde 404 sin subir nada")
    void expedienteInexistente() {
        UUID otro = UUID.randomUUID();
        given(repositorio.bloquearExpediente(LIGA, otro)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.cargar(otro, JPEG)).isInstanceOf(RecursoNoEncontradoException.class);
        verifyNoInteractions(almacenamiento, auditoria);
    }

    @ParameterizedTest
    @EnumSource(value = EstadoExpediente.class, names = {"RESUELTO", "CERRADO"})
    @DisplayName("RF-059 [PROPUESTA]: un expediente resuelto o cerrado no admite evidencias (409 RF-059)")
    void expedienteSinEvidencias(EstadoExpediente estado) {
        given(repositorio.bloquearExpediente(LIGA, EXPEDIENTE))
                .willReturn(Optional.of(expediente(estado, EstadoTemporada.ACTIVA)));

        assertThatThrownBy(() -> servicio.cargar(EXPEDIENTE, JPEG))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.codigo()).isEqualTo("RF-059");
                    assertThat(error.getMessage()).contains("EXP-0001");
                });
        verifyNoInteractions(almacenamiento, auditoria);
    }

    @ParameterizedTest
    @EnumSource(value = EstadoExpediente.class, names = {"ABIERTO", "EN_REVISION", "EN_RECURSO"})
    @DisplayName("RF-059 [PROPUESTA]: abierto, en revisión o en recurso admite evidencias")
    void expedienteConEvidencias(EstadoExpediente estado) {
        given(repositorio.bloquearExpediente(LIGA, EXPEDIENTE))
                .willReturn(Optional.of(expediente(estado, EstadoTemporada.ACTIVA)));

        assertThat(servicio.cargar(EXPEDIENTE, JPEG)).isEqualTo(DTO);
    }

    @Test
    @DisplayName("RF-003: la temporada cerrada no admite evidencias (409 RF-003)")
    void temporadaCerrada() {
        given(repositorio.bloquearExpediente(LIGA, EXPEDIENTE))
                .willReturn(Optional.of(expediente(EstadoExpediente.EN_RECURSO, EstadoTemporada.CERRADA)));

        assertThatThrownBy(() -> servicio.cargar(EXPEDIENTE, JPEG))
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error -> assertThat(error.codigo()).isEqualTo("RF-003"));
        verifyNoInteractions(almacenamiento, auditoria);
    }

    @Test
    @DisplayName("RF-059: 413 y 415 del almacenamiento se propagan sin fila ni auditoría")
    void archivoRechazado() {
        given(almacenamiento.guardar(any(), any()))
                .willThrow(ArchivoRechazadoException.demasiadoGrande(DataSize.ofMegabytes(5)))
                .willThrow(ArchivoRechazadoException.tipoNoPermitido());

        assertThatThrownBy(() -> servicio.cargar(EXPEDIENTE, JPEG))
                .isInstanceOfSatisfying(ArchivoRechazadoException.class,
                        error -> assertThat(error.estado()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE));
        assertThatThrownBy(() -> servicio.cargar(EXPEDIENTE, JPEG))
                .isInstanceOfSatisfying(ArchivoRechazadoException.class,
                        error -> assertThat(error.estado()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE));
        verify(repositorio, never()).insertar(any(), anyLong(), any(), any(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RF-059: el listado exige disciplina.expediente:CONSULTAR en la liga y no expone datos de S3")
    void listar() {
        given(repositorio.listar(LIGA, EXPEDIENTE))
                .willReturn(List.of(new EvidenciaAlmacenada(DTO, GUARDADO.s3Bucket(), GUARDADO.s3Clave())));

        assertThat(servicio.listar(EXPEDIENTE)).containsExactly(DTO);
        verify(autorizacion).exigir(CONSULTAR, ObjetivoAutorizacion.deLiga());
        verifyNoInteractions(almacenamiento, auditoria);
    }

    @Test
    @DisplayName("VAL-024: el listado de un expediente inexistente responde 404")
    void listarInexistente() {
        UUID otro = UUID.randomUUID();
        given(repositorio.buscarExpediente(LIGA, otro)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.listar(otro)).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("RNF-018: el enlace prefirmado se audita como CONSULTAR_EVIDENCIA sin la URL")
    void enlace() {
        EnlaceTemporal enlace = new EnlaceTemporal("https://siglim-documentos-prueba.s3.us-east-2.amazonaws.com/"
                + CLAVE + "?X-Amz-Expires=60", OffsetDateTime.parse("2026-11-30T12:01:00-06:00"));
        given(almacenamiento.generarEnlaceLectura(GUARDADO.s3Bucket(), CLAVE)).willReturn(enlace);

        assertThat(servicio.enlace(EXPEDIENTE, EVIDENCIA)).isEqualTo(enlace);

        verify(autorizacion).exigir(CONSULTAR, ObjetivoAutorizacion.deLiga());
        EventoAuditoria evento = auditado();
        assertThat(evento.accion()).isEqualTo("CONSULTAR_EVIDENCIA");
        assertThat(evento.entidadId()).isEqualTo(EVIDENCIA.toString());
        assertThat(String.valueOf(evento.detalle())).doesNotContain("https://", "X-Amz", CLAVE);
    }

    @Test
    @DisplayName("VAL-024: el enlace de una evidencia de otro expediente responde 404 sin firmar ni auditar")
    void enlaceDeOtroExpediente() {
        UUID otra = UUID.randomUUID();
        given(repositorio.buscarEvidencia(LIGA, EXPEDIENTE, otra)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.enlace(EXPEDIENTE, otra)).isInstanceOf(RecursoNoEncontradoException.class);
        verifyNoInteractions(almacenamiento, auditoria);
    }

    private EventoAuditoria auditado() {
        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(evento.capture());
        return evento.getValue();
    }

    private static ExpedienteDeEvidencias expediente(EstadoExpediente estado, EstadoTemporada temporada) {
        return new ExpedienteDeEvidencias(EXPEDIENTE, "EXP-0001", estado, temporada);
    }

    private static SiglimPropiedades propiedades() {
        return new SiglimPropiedades(null, null, null, LIGA);
    }
}

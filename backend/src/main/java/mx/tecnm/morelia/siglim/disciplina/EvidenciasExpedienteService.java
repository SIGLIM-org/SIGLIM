package mx.tecnm.morelia.siglim.disciplina;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.AlmacenamientoDocumentos;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.ArchivoAlmacenado;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.CarpetaDocumento;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.ClaveDocumento;
import mx.tecnm.morelia.siglim.compartido.almacenamiento.EnlaceTemporal;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.UsuarioActual;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.EvidenciasExpedienteRepository.EvidenciaAlmacenada;
import mx.tecnm.morelia.siglim.disciplina.EvidenciasExpedienteRepository.ExpedienteDeEvidencias;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Evidencias de un expediente disciplinario en el almacenamiento privado (RF-059, ADR-0013): carga,
 * listado y enlace de lectura.
 *
 * <ul>
 *   <li><b>Permisos y ámbito (ADR-0007).</b> Cargar exige {@code disciplina.expediente:RESOLVER} y
 *       consultar (listado y enlace) {@code disciplina.expediente:CONSULTAR}, los dos sobre
 *       {@link ObjetivoAutorizacion#deLiga()}. <b>[PROPUESTA]</b> Las evidencias solo las ve el ámbito
 *       {@code LIGA} (Comisión Disciplinaria, Presidente): pueden mostrar a terceros (fotos, videos de
 *       una riña) y el ERS no dice que el club o el jugador involucrado las consulten. Con el permiso
 *       en ámbito {@code CLUB} o {@code PROPIO} la respuesta es {@code 404} (VAL-024).</li>
 *   <li><b>Orden de errores (como DEC-91).</b> permiso ({@code 403 VAL-015}) o ámbito ({@code 404})
 *       → falta el archivo ({@code 400 VALIDACION}) → expediente inexistente en la liga
 *       ({@code 404}) → temporada {@code CERRADA} ({@code 409 RF-003}) → expediente
 *       {@code RESUELTO} o {@code CERRADO} ({@code 409 RF-059}) → archivo (400 vacío,
 *       {@code 413 ARCHIVO_DEMASIADO_GRANDE}, {@code 415 TIPO_ARCHIVO_NO_PERMITIDO}, de
 *       {@link AlmacenamientoDocumentos#guardar}). La subida a S3 va al final para no dejar objetos
 *       huérfanos por un error previsible.</li>
 *   <li><b>Auditoría (RF-093).</b> {@code CARGAR_EVIDENCIA} y {@code CONSULTAR_EVIDENCIA} en
 *       {@code M-09}, entidad {@code documentos}, en la misma transacción. El detalle nunca lleva la
 *       URL (guardada o prefirmada), el bucket, la clave, el SHA-256 ni el nombre del archivo.</li>
 * </ul>
 *
 * <p>Refs: B-18.1, RF-003, RF-059, RF-093, RNF-018, VAL-015, VAL-024, ADR-0007, ADR-0013
 */
@Service
public class EvidenciasExpedienteService {

    private static final String RESOLVER = "disciplina.expediente:RESOLVER";
    private static final String CONSULTAR = "disciplina.expediente:CONSULTAR";
    private static final String MODULO = "M-09";
    private static final String ENTIDAD = "documentos";
    /**
     * [PROPUESTA] Estados en los que el expediente admite evidencias: mientras se investiga, se revisa
     * o se atiende un recurso. Resuelto o cerrado, la resolución ya se emitió sobre lo que había.
     */
    private static final Set<EstadoExpediente> ADMITEN_EVIDENCIAS =
            Set.of(EstadoExpediente.ABIERTO, EstadoExpediente.EN_REVISION, EstadoExpediente.EN_RECURSO);

    private final EvidenciasExpedienteRepository evidencias;
    private final AlmacenamientoDocumentos almacenamiento;
    private final Autorizacion autorizacion;
    private final AuditoriaService auditoria;
    private final UUID ligaId;

    EvidenciasExpedienteService(EvidenciasExpedienteRepository evidencias, AlmacenamientoDocumentos almacenamiento,
            Autorizacion autorizacion, AuditoriaService auditoria, SiglimPropiedades propiedades) {
        this.evidencias = evidencias;
        this.almacenamiento = almacenamiento;
        this.autorizacion = autorizacion;
        this.auditoria = auditoria;
        this.ligaId = propiedades.ligaId();
    }

    /**
     * Adjunta una evidencia al expediente (RF-059). Se guarda en la carpeta {@code evidencias} con el
     * MIME detectado por su firma; el nombre original y el {@code Content-Type} declarado se ignoran.
     *
     * @param archivo bytes del archivo; {@code null} si no vino la parte
     */
    @Transactional
    public EvidenciaDto cargar(UUID expedienteId, byte[] archivo) {
        autorizacion.exigir(RESOLVER, ObjetivoAutorizacion.deLiga());
        if (archivo == null) {
            throw ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION,
                    "Selecciona el archivo de la evidencia.");
        }
        ExpedienteDeEvidencias expediente = evidencias.bloquearExpediente(ligaId, expedienteId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Expediente " + expedienteId));
        if (expediente.temporadaEstado() == EstadoTemporada.CERRADA) {
            throw ReglaNegocioException.conflicto("RF-003",
                    "La temporada del expediente está cerrada: ya no se le agregan evidencias.");
        }
        if (!ADMITEN_EVIDENCIAS.contains(expediente.estado())) {
            throw ReglaNegocioException.conflicto("RF-059", "El expediente " + expediente.folio() + " está "
                    + (expediente.estado() == EstadoExpediente.RESUELTO ? "resuelto" : "cerrado")
                    + ": solo se agregan evidencias mientras está abierto, en revisión o en recurso.");
        }

        UUID documentoId = UUID.randomUUID();
        ArchivoAlmacenado guardado = almacenamiento.guardar(
                new ClaveDocumento(ligaId, CarpetaDocumento.EVIDENCIAS, expediente.id(), documentoId), archivo);
        evidencias.insertar(documentoId, evidencias.tipoEvidencia(), expediente.id(), guardado,
                UsuarioActual.idRequerido());

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("expedienteId", expediente.id().toString());
        detalle.put("tipoMime", guardado.tipoMime());
        detalle.put("tamanoBytes", guardado.tamanoBytes());
        auditar("CARGAR_EVIDENCIA", documentoId, detalle);
        return evidencias.buscarEvidencia(ligaId, expediente.id(), documentoId)
                .map(EvidenciaAlmacenada::dto)
                .orElseThrow(() -> new IllegalStateException("La evidencia " + documentoId + " no es visible tras guardarla"));
    }

    /** Evidencias del expediente, de la más antigua a la más reciente; {@code 404} si no existe. */
    @Transactional(readOnly = true)
    public List<EvidenciaDto> listar(UUID expedienteId) {
        autorizacion.exigir(CONSULTAR, ObjetivoAutorizacion.deLiga());
        evidencias.buscarExpediente(ligaId, expedienteId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Expediente " + expedienteId));
        return evidencias.listar(ligaId, expedienteId).stream().map(EvidenciaAlmacenada::dto).toList();
    }

    /**
     * URL prefirmada de lectura con la vigencia configurada, 60 s (RNF-018). La URL no se guarda ni
     * se audita; la consulta se audita como {@code CONSULTAR_EVIDENCIA}, por eso la transacción no es
     * de solo lectura.
     *
     * <p>Orden de errores: permiso ({@code 403 VAL-015}) o ámbito ({@code 404}) → evidencia
     * inexistente o de otro expediente ({@code 404}) → {@code 503 SERVICIO_NO_DISPONIBLE} si no se
     * puede firmar.
     */
    @Transactional
    public EnlaceTemporal enlace(UUID expedienteId, UUID evidenciaId) {
        autorizacion.exigir(CONSULTAR, ObjetivoAutorizacion.deLiga());
        EvidenciaAlmacenada evidencia = evidencias.buscarEvidencia(ligaId, expedienteId, evidenciaId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Evidencia " + evidenciaId));

        EnlaceTemporal enlace = almacenamiento.generarEnlaceLectura(evidencia.s3Bucket(), evidencia.s3Clave());
        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("expedienteId", expedienteId.toString());
        auditar("CONSULTAR_EVIDENCIA", evidenciaId, detalle);
        return enlace;
    }

    private void auditar(String accion, UUID documentoId, Map<String, Object> detalle) {
        auditoria.registrar(new EventoAuditoria(ligaId, MODULO, accion, ENTIDAD, documentoId.toString(), null,
                detalle));
    }
}

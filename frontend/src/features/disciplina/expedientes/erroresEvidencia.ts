import { ApiError } from '@/lib/api/ApiError'

/** Qué hace la sección de evidencias con un error de carga (como DEC-114). */
export type AccionErrorEvidencia = {
  /** `archivo`: se marca junto al archivo elegido; `general`: aviso de la sección. */
  lugar: 'archivo' | 'general'
  mensaje: string
  /** El expediente o su temporada ya no admiten evidencias: se recarga y se oculta la carga. */
  soloLectura: boolean
}

const ERROR_GENERICO = 'No se pudo subir la evidencia. Revisa tu conexión e intenta de nuevo.'

/**
 * Traduce el error de `POST /expedientes/{id}/evidencias` por `codigo`, nunca por el texto (DEC-63).
 * El mensaje es siempre el `detail` del backend.
 *
 * Refs: B-18.2, RF-059, RF-003
 */
export function accionErrorEvidencia(error: unknown): AccionErrorEvidencia {
  if (!(error instanceof ApiError)) {
    return { lugar: 'general', mensaje: ERROR_GENERICO, soloLectura: false }
  }

  const { codigo, detail } = error.problema
  const mensaje = detail || ERROR_GENERICO

  switch (codigo) {
    case 'ARCHIVO_DEMASIADO_GRANDE':
    case 'TIPO_ARCHIVO_NO_PERMITIDO':
      return { lugar: 'archivo', mensaje, soloLectura: false }
    // El expediente se resolvió o cerró (RF-059) o su temporada se cerró (RF-003) mientras tanto.
    case 'RF-059':
    case 'RF-003':
      return { lugar: 'general', mensaje, soloLectura: true }
    default:
      // VAL-015, NO_ENCONTRADO, VALIDACION y lo demás: el detail explica la causa.
      return { lugar: 'general', mensaje, soloLectura: false }
  }
}

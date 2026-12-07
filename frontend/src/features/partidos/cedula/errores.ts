import { ApiError } from '@/lib/api/ApiError'

/** El `detail` del problema (ya explica la causa) o un mensaje genérico si no hubo respuesta. */
export function mensajeDeError(error: unknown, generico: string): string {
  return error instanceof ApiError ? error.problema.detail : generico
}

/** Mensaje cuando una acción de la cédula no obtuvo respuesta del servidor (DEC-239). */
export const SIN_RESPUESTA = 'No se pudo completar la operación. Revisa tu conexión e intenta de nuevo.'

/**
 * Qué hace la pantalla con el error de una acción de la cédula (DEC-239), decidido por el estado HTTP
 * y nunca por el texto (DEC-63):
 * - `CAMPO`: `400` (p. ej. observaciones de la devolución, `RF-123` o `VALIDACION`); el modal sigue
 *   abierto con el `detail` en el campo.
 * - `ESTADO`: cualquier otro `4xx` (`403 VAL-021`/`VAL-015`, `404`, `409 RF-123`/`RF-124`/`RF-127`);
 *   la pantalla estaba desactualizada o la regla lo impide: se cierra el modal, se muestra el `detail`
 *   y se vuelven a pedir la cédula y la bandeja. Reintentar no cambiaría nada.
 * - `REINTENTAR`: sin respuesta o error del servidor (`5xx`); el modal sigue abierto y se puede
 *   intentar de nuevo.
 */
export function tratamientoDeError(error: unknown): 'CAMPO' | 'ESTADO' | 'REINTENTAR' {
  if (!(error instanceof ApiError)) {
    return 'REINTENTAR'
  }
  if (error.estado === 400) {
    return 'CAMPO'
  }
  return error.estado > 400 && error.estado < 500 ? 'ESTADO' : 'REINTENTAR'
}

/**
 * Mensaje de un error de acción de la cédula: el `detail` del backend o, sin respuesta, el genérico.
 * El cliente convierte una caída de red en `503 SERVICIO_NO_DISPONIBLE`, que ya trae su explicación.
 */
export function mensajeDeAccion(error: unknown): string {
  return mensajeDeError(error, SIN_RESPUESTA)
}

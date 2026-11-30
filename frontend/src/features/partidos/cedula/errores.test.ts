import { describe, expect, it } from 'vitest'
import { mensajeDeAccion, SIN_RESPUESTA, tratamientoDeError } from '@/features/partidos/cedula/errores'
import { ApiError } from '@/lib/api/ApiError'

const problema = (status: number, codigo: string) =>
  new ApiError({ title: 'Error', status, codigo, detail: `Detalle ${codigo}` })

describe('tratamientoDeError (H-17.3, DEC-239)', () => {
  it('H-17.3 · DEC-239: un 400 se muestra en el campo del modal', () => {
    expect(tratamientoDeError(problema(400, 'RF-123'))).toBe('CAMPO')
    expect(tratamientoDeError(problema(400, 'VALIDACION'))).toBe('CAMPO')
  })

  it('H-17.3 · DEC-239: 403 y 409 cierran el modal y reconsultan el estado', () => {
    expect(tratamientoDeError(problema(403, 'VAL-021'))).toBe('ESTADO')
    expect(tratamientoDeError(problema(403, 'VAL-015'))).toBe('ESTADO')
    expect(tratamientoDeError(problema(409, 'RF-123'))).toBe('ESTADO')
    expect(tratamientoDeError(problema(409, 'RF-124'))).toBe('ESTADO')
    expect(tratamientoDeError(problema(409, 'RF-127'))).toBe('ESTADO')
    expect(tratamientoDeError(problema(404, 'NO_ENCONTRADO'))).toBe('ESTADO')
  })

  it('H-17.3 · DEC-239: sin respuesta o un 5xx dejan reintentar', () => {
    expect(tratamientoDeError(new TypeError('Failed to fetch'))).toBe('REINTENTAR')
    expect(tratamientoDeError(problema(503, 'SERVICIO_NO_DISPONIBLE'))).toBe('REINTENTAR')
    expect(tratamientoDeError(problema(500, 'ERROR_INTERNO'))).toBe('REINTENTAR')
  })

  it('H-17.3 · DEC-239: el mensaje es el detail del backend o el genérico sin respuesta', () => {
    expect(mensajeDeAccion(problema(409, 'RF-123'))).toBe('Detalle RF-123')
    expect(mensajeDeAccion(new TypeError('Failed to fetch'))).toBe(SIN_RESPUESTA)
  })
})

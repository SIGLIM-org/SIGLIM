import { describe, expect, it } from 'vitest'
import type { BorradorSancion } from '@/features/disciplina/expedientes/efectos'
import { validarResolucion } from '@/features/disciplina/expedientes/formulario'
import type { Articulo } from '@/features/disciplina/tipos'

const FUNDAMENTOS = 'Conducta acreditada con el informe del árbitro.'

function articulo(cambios: Partial<Articulo> = {}): Articulo {
  return {
    id: 'a1', numero: '48', descripcion: 'Juego brusco grave', tipoSancion: 'SUSPENSION_PARTIDOS', sujeto: 'JUGADOR',
    efecto: 'HACIA_ADELANTE', aplicacionAutomatica: false, partidosSuspension: 3, puntos: null, montoMulta: null,
    otorgaDefaultRestantes: true, activo: true, esDemo: false, ...cambios,
  }
}

const borrador = (cambios: Partial<BorradorSancion> = {}): BorradorSancion => ({
  sujetoId: 'p1', partidos: '3', puntos: '', monto: '', vigenteDesde: '2035-09-09', vigenteHasta: '', ...cambios,
})

describe('validarResolucion (F-31, convenciones §6.9)', () => {
  it('RF-062: arma la petición con el sujeto según el artículo y solo los valores de su tipo', () => {
    expect(validarResolucion({ sinSancion: false, articulo: articulo(), fundamentos: `  ${FUNDAMENTOS} `,
      sanciones: [borrador({ vigenteHasta: '2035-12-31' })] })).toEqual({
      valida: true,
      peticion: {
        articuloId: 'a1', fundamentos: FUNDAMENTOS, sinSancion: false,
        sanciones: [{ personaId: 'p1', partidos: 3, vigenteDesde: '2035-09-09' }],
      },
    })

    const multa = validarResolucion({ sinSancion: false, articulo: articulo({ tipoSancion: 'MULTA', sujeto: 'EQUIPO' }),
      fundamentos: FUNDAMENTOS, sanciones: [borrador({ sujetoId: 'e1', monto: '150.50', vigenteHasta: '2035-12-31' })] })
    expect(multa).toEqual({
      valida: true,
      peticion: {
        articuloId: 'a1', fundamentos: FUNDAMENTOS, sinSancion: false,
        sanciones: [{ equipoId: 'e1', monto: 150.5, vigenteDesde: '2035-09-09', vigenteHasta: '2035-12-31' }],
      },
    })
  })

  it('sin sanción no exige artículo ni manda sanciones', () => {
    expect(validarResolucion({ sinSancion: true, articulo: null, fundamentos: FUNDAMENTOS, sanciones: [borrador()] }))
      .toEqual({ valida: true, peticion: { fundamentos: FUNDAMENTOS, sinSancion: true, sanciones: [] } })
  })

  it('VAL-012: sin artículo el expediente sigue en revisión', () => {
    expect(validarResolucion({ sinSancion: false, articulo: null, fundamentos: FUNDAMENTOS, sanciones: [] })).toEqual({
      valida: false,
      errores: { articuloId: 'Elige el artículo del reglamento. Sin artículo, el expediente sigue en revisión.' },
    })
  })

  it('marca cada campo con la misma clave que usa el backend', () => {
    const resultado = validarResolucion({
      sinSancion: false,
      articulo: articulo({ tipoSancion: 'BAJA', partidosSuspension: null }),
      fundamentos: 'corto',
      sanciones: [borrador({ sujetoId: '' }), borrador({ vigenteDesde: '', vigenteHasta: '2035-01-01' }),
        borrador({ vigenteDesde: '2035-09-09', vigenteHasta: '2035-09-01' }), borrador()],
    })

    expect(resultado.valida).toBe(false)
    expect(resultado.valida ? {} : resultado.errores).toEqual({
      fundamentos: 'Escribe los fundamentos en 10 a 4000 caracteres.',
      'sanciones[0]': 'Elige a quién se sanciona.',
      'sanciones[1].vigenteDesde': 'Indica desde cuándo aplica.',
      'sanciones[2]': 'Ya hay otra sanción para esta misma persona o equipo.',
      'sanciones[2].vigenteHasta': 'No puede ser anterior al inicio de la vigencia.',
      'sanciones[3]': 'Ya hay otra sanción para esta misma persona o equipo.',
    })
  })

  it('rechaza partidos, puntos o montos fuera de rango', () => {
    const errores = (tipo: Articulo['tipoSancion'], cambios: Partial<BorradorSancion>) => {
      const resultado = validarResolucion({ sinSancion: false, articulo: articulo({ tipoSancion: tipo }),
        fundamentos: FUNDAMENTOS, sanciones: [borrador(cambios)] })
      return resultado.valida ? {} : resultado.errores
    }

    expect(errores('SUSPENSION_PARTIDOS', { partidos: '0' })).toHaveProperty(['sanciones[0].partidos'])
    expect(errores('PERDIDA_PUNTOS', { puntos: '40000' })).toHaveProperty(['sanciones[0].puntos'])
    expect(errores('MULTA', { monto: '10.555' })).toHaveProperty(['sanciones[0].monto'])
  })
})

import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  borradorInicial,
  hoyEnMexico,
  sancionables,
  vistaPrevia,
  type BorradorSancion,
} from '@/features/disciplina/expedientes/efectos'
import type { Involucrado } from '@/features/disciplina/expedientes/tipos'
import type { Articulo } from '@/features/disciplina/tipos'

const involucrados: Involucrado[] = [
  { personaId: 'p1', equipoId: null, nombre: 'Miguel Pantoja' },
  { personaId: 'p2', equipoId: null, nombre: null },
  { personaId: null, equipoId: 'e1', nombre: 'Halcones Primera' },
]

function articulo(cambios: Partial<Articulo>): Articulo {
  return {
    id: 'a1', numero: '48', descripcion: 'Juego brusco grave', tipoSancion: 'SUSPENSION_PARTIDOS', sujeto: 'JUGADOR',
    efecto: 'HACIA_ADELANTE', aplicacionAutomatica: false, partidosSuspension: 3, puntos: null, montoMulta: null,
    otorgaDefaultRestantes: true, activo: true, esDemo: true, ...cambios,
  }
}

const borrador = (cambios: Partial<BorradorSancion> = {}): BorradorSancion => ({
  sujetoId: 'p1', partidos: '3', puntos: '', monto: '', vigenteDesde: '2035-09-09', vigenteHasta: '', ...cambios,
})

afterEach(() => vi.restoreAllMocks())

describe('vista previa de efectos (H-27.3)', () => {
  it('RF-064: la suspensión de un jugador bloquea su alineación y su vigencia es por partidos', () => {
    const [previa] = vistaPrevia(articulo({}), [borrador()], involucrados)

    expect(previa).toEqual({
      sancionado: 'Miguel Pantoja',
      sancion: 'Suspensión por 3 partidos',
      vigencia: 'Desde el 9 sep 2035 hasta cumplir 3 partidos',
      efectos: [{ tono: 'bloqueo', texto: 'No podrá alinearse en ninguna cédula mientras la sanción esté vigente.' }],
    })
  })

  it('RF-130, RF-132: la baja de un equipo lo da de baja, bloquea su programación y otorga sus pendientes', () => {
    const [previa] = vistaPrevia(
      articulo({ tipoSancion: 'BAJA', sujeto: 'EQUIPO', partidosSuspension: null }),
      [borrador({ sujetoId: 'e1', vigenteHasta: '2035-12-31' })],
      involucrados,
    )

    expect(previa.sancionado).toBe('Halcones Primera')
    expect(previa.vigencia).toBe('Del 9 sep 2035 al 31 dic 2035')
    expect(previa.efectos).toEqual([
      { tono: 'bloqueo', texto: 'El equipo queda dado de baja al emitir la resolución.' },
      { tono: 'bloqueo', texto: 'No se le podrán programar partidos mientras la sanción esté vigente.' },
      {
        tono: 'calculo',
        texto: 'Sus partidos pendientes de la temporada se dan por ganados al rival con el marcador por default.',
      },
    ])
  })

  it('DEC-302: sin «otorga default a restantes» la baja no promete los partidos pendientes', () => {
    const [previa] = vistaPrevia(
      articulo({ tipoSancion: 'BAJA', sujeto: 'EQUIPO', partidosSuspension: null, otorgaDefaultRestantes: false }),
      [borrador({ sujetoId: 'e1' })],
      involucrados,
    )

    expect(previa.efectos.map((efecto) => efecto.tono)).toEqual(['bloqueo', 'bloqueo'])
  })

  it('RF-131: el efecto retroactivo de un jugador hace perder a su equipo los partidos en que lo alineó', () => {
    const [previa] = vistaPrevia(articulo({ efecto: 'RETROACTIVO' }), [borrador()], involucrados)

    expect(previa.efectos).toEqual([
      { tono: 'bloqueo', texto: 'No podrá alinearse en ninguna cédula mientras la sanción esté vigente.' },
      {
        tono: 'calculo',
        texto:
          'Su equipo pierde por default los partidos ya jugados de la temporada en que lo alineó; los que ya había perdido no cambian.',
      },
    ])
  })

  it('la pérdida de puntos cambia la tabla; pérdida de partido y el retroactivo de un equipo no se aplican solos', () => {
    expect(
      vistaPrevia(articulo({ tipoSancion: 'PERDIDA_PUNTOS', sujeto: 'EQUIPO', puntos: 3 }),
        [borrador({ sujetoId: 'e1', puntos: '1' })], involucrados)[0].efectos,
    ).toEqual([{ tono: 'calculo', texto: 'Se descontará 1 punto en la tabla de posiciones.' }])

    const multa = vistaPrevia(articulo({ tipoSancion: 'MULTA', montoMulta: 500 }),
      [borrador({ monto: '750.5' })], involucrados)[0]
    expect(multa.sancion).toBe('Multa de $750.50')
    expect(multa.vigencia).toBe('Desde el 9 sep 2035, sin fecha de fin')
    expect(multa.efectos).toEqual([
      {
        tono: 'cobro',
        texto: 'Se genera un cobro pendiente en Tesorería por el monto, a cargo del club y el equipo de su registro.',
      },
    ])

    const retroactivo = vistaPrevia(
      articulo({ tipoSancion: 'PERDIDA_PARTIDO', sujeto: 'EQUIPO', efecto: 'RETROACTIVO' }),
      [borrador({ sujetoId: 'e1' })], involucrados)[0]
    expect(retroactivo.efectos).toHaveLength(2)
    expect(retroactivo.efectos.every((efecto) => efecto.tono === 'pendiente')).toBe(true)
  })

  it('RF-133: la multa anuncia su cobro en Tesorería, a cargo de quien lo paga según el sancionado', () => {
    const cargo = (sujeto: 'EQUIPO' | 'CLUB') =>
      vistaPrevia(articulo({ tipoSancion: 'MULTA', sujeto, montoMulta: 1500 }),
        [borrador({ sujetoId: 'e1', monto: '1500' })], involucrados)[0].efectos

    expect(cargo('EQUIPO')).toEqual([
      { tono: 'cobro', texto: 'Se genera un cobro pendiente en Tesorería por el monto, a cargo del equipo y su club.' },
    ])
    expect(cargo('CLUB')).toEqual([
      { tono: 'cobro', texto: 'Se genera un cobro pendiente en Tesorería por el monto, a cargo del club.' },
    ])
  })

  it('RNF-012: sin elegir o sin acceso a la persona no muestra datos que la sesión no ve', () => {
    const previas = vistaPrevia(articulo({}), [borrador({ sujetoId: '' }), borrador({ sujetoId: 'p2' })], involucrados)

    expect(previas.map((previa) => previa.sancionado)).toEqual(['Sin elegir', 'Persona sin acceso a sus datos'])
  })

  it('RF-058: solo se sanciona a personas (JUGADOR) o equipos (EQUIPO) involucrados; a un club no, desde aquí', () => {
    expect(sancionables('JUGADOR', involucrados).map((involucrado) => involucrado.personaId)).toEqual(['p1', 'p2'])
    expect(sancionables('EQUIPO', involucrados).map((involucrado) => involucrado.equipoId)).toEqual(['e1'])
    expect(sancionables('CLUB', involucrados)).toEqual([])
  })

  it('RF-063: el borrador toma los valores del artículo y la vigencia desde hoy en México', () => {
    // 05:00 UTC del 10 de septiembre: en Ciudad de México todavía es el 9.
    vi.spyOn(Date, 'now').mockReturnValue(Date.parse('2035-09-10T05:00:00Z'))

    expect(hoyEnMexico()).toBe('2035-09-09')
    expect(borradorInicial(articulo({}), 'p1', hoyEnMexico())).toEqual(borrador())
  })
})

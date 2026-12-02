import { describe, expect, it, vi } from 'vitest'
import {
  ajustarATemporada,
  cambiosDeFiltro,
  contarFiltros,
  escribirFiltros,
  esFechaValida,
  esUuid,
  leerFiltros,
  leerPagina,
} from '@/features/portal/filtros'
import { rutaPortal } from '@/features/portal/api'
import {
  etiquetaJornadaCalendario,
  formatearDiferencia,
  formatearFecha,
  formatearFechaDeInstante,
  formatearRangoCorto,
  formatearRangoFechas,
  jornadaActual,
  textoPartidosSuspension,
  textoVigencia,
  nombreGrupo,
  nombreTemporada,
} from '@/features/portal/formato'
import type { TemporadaPublica } from '@/features/portal/tipos'

// Este archivo importa `rutaPortal` de api.ts, que carga el cliente y la configuración;
// sin la simulación, falla al importarse en una máquina sin .env.local.
vi.mock('@/lib/api/cliente', () => ({ api: { get: vi.fn() } }))

const CATEGORIA = '11111111-1111-4111-8111-111111111111'
const GRUPO = '22222222-2222-4222-8222-222222222222'
const OTRO_GRUPO = '33333333-3333-4333-8333-333333333333'
const EQUIPO = '44444444-4444-4444-8444-444444444444'

const TEMPORADA: TemporadaPublica = {
  id: '55555555-5555-4555-8555-555555555555',
  nombre: '2026',
  estado: 'ACTIVA',
  fechaInicio: '2026-08-01',
  parametrosDemo: true,
  categorias: [
    {
      id: CATEGORIA,
      nombre: 'Primera Fuerza',
      tipo: 'LIBRE',
      orden: 1,
      grupos: [{ id: GRUPO, nombre: 'A' }],
    },
  ],
}

const leer = (consulta: string) => leerFiltros(new URLSearchParams(consulta))

describe('filtros del portal', () => {
  it('H-19.2 · DEC-252: acepta fechas AAAA-MM-DD que existen', () => {
    expect(esFechaValida('2026-11-30')).toBe(true)
    expect(esFechaValida('2028-02-29')).toBe(true)
    expect(esFechaValida('2026-02-30')).toBe(false)
    expect(esFechaValida('2026-13-01')).toBe(false)
    expect(esFechaValida('30-11-2026')).toBe(false)
    expect(esFechaValida('')).toBe(false)
    expect(esFechaValida(null)).toBe(false)
  })

  it('H-19.2 · DEC-252: acepta solo ids con formato UUID', () => {
    expect(esUuid(CATEGORIA)).toBe(true)
    expect(esUuid('no-es-uuid')).toBe(false)
    expect(esUuid(`${CATEGORIA}x`)).toBe(false)
    expect(esUuid(undefined)).toBe(false)
  })

  it('H-19.2 · DEC-252: lee los filtros válidos de la URL', () => {
    expect(
      leer(
        `semana=2026-11-23&categoria=${CATEGORIA}&grupo=${GRUPO}&equipo=${EQUIPO}`,
      ),
    ).toEqual({
      semana: '2026-11-23',
      categoriaId: CATEGORIA,
      grupoId: GRUPO,
      equipoId: EQUIPO,
    })
    expect(leer('desde=2026-11-17&hasta=2026-11-23')).toEqual({
      desde: '2026-11-17',
      hasta: '2026-11-23',
    })
  })

  it('H-19.2 · DEC-252: ignora lo inválido en lugar de pedir algo que termine en 400', () => {
    expect(leer('semana=mañana&categoria=1&equipo=x')).toEqual({})
    expect(leer('desde=2026-11-23&hasta=2026-11-17')).toEqual({})
    expect(leer('desde=2026-11-01&hasta=2026-12-15')).toEqual({})
    expect(leer('desde=2026-11-17')).toEqual({})
    expect(leer(`grupo=${GRUPO}`)).toEqual({})
  })

  it('H-19.2 · DEC-252: acepta un rango de hasta 31 días', () => {
    expect(leer('desde=2026-11-01&hasta=2026-12-01')).toEqual({
      desde: '2026-11-01',
      hasta: '2026-12-01',
    })
    expect(leer('desde=2026-11-01&hasta=2026-12-02')).toEqual({})
  })

  it('H-19.2 · DEC-254: descarta la categoría o el grupo que no están en la temporada', () => {
    expect(
      ajustarATemporada({ categoriaId: CATEGORIA, grupoId: GRUPO, equipoId: EQUIPO }, TEMPORADA),
    ).toEqual({ categoriaId: CATEGORIA, grupoId: GRUPO, equipoId: EQUIPO })
    expect(ajustarATemporada({ categoriaId: CATEGORIA, grupoId: OTRO_GRUPO }, TEMPORADA)).toEqual({
      categoriaId: CATEGORIA,
      grupoId: undefined,
      equipoId: undefined,
    })
    expect(ajustarATemporada({ categoriaId: OTRO_GRUPO, grupoId: GRUPO }, TEMPORADA)).toEqual({
      categoriaId: undefined,
      grupoId: undefined,
      equipoId: undefined,
    })
  })

  it('H-19.2 · DEC-254: cambiar la categoría limpia grupo y equipo', () => {
    expect(cambiosDeFiltro('categoriaId', CATEGORIA)).toEqual({
      categoria: CATEGORIA,
      grupo: undefined,
      equipo: undefined,
    })
    expect(cambiosDeFiltro('grupoId', GRUPO)).toEqual({ grupo: GRUPO })
    expect(cambiosDeFiltro('equipoId', undefined)).toEqual({ equipo: undefined })
  })

  it('H-19.2: escribe y quita parámetros sin tocar los demás', () => {
    const parametros = new URLSearchParams(`semana=2026-11-23&categoria=${CATEGORIA}`)

    expect(escribirFiltros(parametros, { categoria: undefined, equipo: EQUIPO }).toString()).toBe(
      `semana=2026-11-23&equipo=${EQUIPO}`,
    )
    expect(contarFiltros({ categoriaId: CATEGORIA, equipoId: EQUIPO })).toBe(2)
  })

  it('H-19.2 · DEC-252: la petición lleva solo los filtros con valor', () => {
    expect(rutaPortal('resultados')).toBe('publico/resultados')
    expect(
      rutaPortal('programacion', {
        equipoId: EQUIPO,
        desde: '2026-11-23',
        hasta: '2026-11-29',
        categoriaId: '',
      }),
    ).toBe(`publico/programacion?desde=2026-11-23&hasta=2026-11-29&equipoId=${EQUIPO}`)
  })

  it('H-19.2 · DEC-253 y DEC-256: formatos de rango, temporada, grupo y diferencia de goles', () => {
    expect(formatearRangoCorto('2026-11-23', '2026-11-29')).toBe('23 – 29 nov 2026')
    expect(formatearRangoCorto('2026-11-30', '2026-12-06')).toBe('30 nov – 6 dic 2026')
    expect(formatearRangoCorto('2026-12-28', '2027-01-03')).toBe('28 dic 2026 – 3 ene 2027')
    expect(nombreGrupo('A')).toBe('Grupo A')
    expect(nombreGrupo('Grupo 1')).toBe('Grupo 1')
    expect(nombreTemporada('2026')).toBe('Temporada 2026')
    expect(nombreTemporada('Temporada 2026')).toBe('Temporada 2026')
    expect(formatearDiferencia(5)).toBe('+5')
    expect(formatearDiferencia(-3)).toBe('-3')
    expect(formatearDiferencia(0)).toBe('0')
  })
})

describe('formato del portal (B-26.2)', () => {
  it('fechas cortas con año, de un día o de un instante en la zona de la liga', () => {
    expect(formatearFecha('2026-11-20')).toBe('20 nov 2026')
    expect(formatearFechaDeInstante('2026-11-26T03:00:00Z')).toBe('25 nov 2026')
    expect(formatearRangoFechas('2026-11-28', '2026-11-29')).toBe('28 – 29 nov 2026')
    expect(formatearRangoFechas('2026-11-28', '2026-11-28')).toBe('28 nov 2026')
  })

  it('DEC-281: rótulo de jornada y jornada actual', () => {
    expect(etiquetaJornadaCalendario({ numero: 3, faseFinal: false })).toBe('Jornada 3')
    expect(etiquetaJornadaCalendario({ numero: 1, faseFinal: true })).toBe('Fase final · Jornada 1')

    const jornadas = [
      { id: 'j1', fechaFin: '2026-11-22' },
      { id: 'j2', fechaFin: null },
      { id: 'j3', fechaFin: '2026-11-30' },
      { id: 'j4', fechaFin: '2026-12-06' },
    ]
    expect(jornadaActual(jornadas, '2026-11-30')).toBe('j3')
    expect(jornadaActual(jornadas, '2026-12-01')).toBe('j4')
    expect(jornadaActual(jornadas, '2026-12-07')).toBeUndefined()
  })

  it('DEC-283: partidos de suspensión y vigencia', () => {
    expect(textoPartidosSuspension(3, 1)).toBe('3 partidos (1 cumplido)')
    expect(textoPartidosSuspension(1, 0)).toBe('1 partido (0 cumplidos)')
    expect(textoPartidosSuspension(2, null)).toBe('2 partidos')
    expect(textoVigencia('2026-11-20', null)).toBe('Desde 20 nov 2026')
    expect(textoVigencia('2026-11-20', '2026-12-05')).toBe('Desde 20 nov 2026 hasta 5 dic 2026')
  })

  it('DEC-282: ?pagina= empieza en 1 y lo inválido es la página 1', () => {
    expect(leerPagina(null)).toBe(1)
    expect(leerPagina('3')).toBe(3)
    expect(leerPagina('2147483647')).toBe(2147483647)
    for (const invalido of ['0', '-2', 'dos', '1.5', '', '2147483648', '99999999999999999999']) {
      expect(leerPagina(invalido)).toBe(1)
    }
  })
})

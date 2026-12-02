import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PortalCalendario } from '@/features/portal/PortalCalendario'
import type {
  CalendarioPublico,
  JornadaCalendario,
  PartidoJugadoCalendario,
  TemporadaPublica,
} from '@/features/portal/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get } = vi.hoisted(() => ({ get: vi.fn() }))

vi.mock('@/lib/api/cliente', () => ({ api: { get } }))

const PRIMERA = '11111111-1111-4111-8111-111111111111'
const VETERANOS = '22222222-2222-4222-8222-222222222222'
const GRUPO_A = '33333333-3333-4333-8333-333333333333'
const GRUPO_B = '44444444-4444-4444-8444-444444444444'

const TEMPORADA: TemporadaPublica = {
  id: '77777777-7777-4777-8777-777777777777',
  nombre: '2026',
  estado: 'ACTIVA',
  fechaInicio: '2026-08-01',
  parametrosDemo: true,
  categorias: [
    {
      id: PRIMERA,
      nombre: 'Primera Fuerza',
      tipo: 'LIBRE',
      orden: 1,
      grupos: [
        { id: GRUPO_A, nombre: 'A' },
        { id: GRUPO_B, nombre: 'B' },
      ],
    },
    { id: VETERANOS, nombre: 'Veteranos', tipo: 'VETERANOS', orden: 2, grupos: [] },
  ],
}

function partido(
  id: string,
  datos: Partial<PartidoJugadoCalendario> = {},
): PartidoJugadoCalendario {
  return {
    id,
    descanso: false,
    inicio: '2026-11-29T10:00:00-06:00',
    cancha: { nombre: 'Cancha 2' },
    sede: 'Unidad Deportiva Morelos',
    equipoLocal: { id: 'eq-halcones', nombre: 'Halcones' },
    equipoVisitante: { id: 'eq-toros', nombre: 'Toros' },
    estado: 'PROGRAMADO',
    resultado: null,
    ...datos,
  }
}

const JORNADAS: JornadaCalendario[] = [
  {
    id: 'j1',
    numero: 1,
    faseFinal: false,
    fechaInicio: '2026-11-21',
    fechaFin: '2026-11-22',
    partidos: [
      partido('p1', {
        inicio: '2026-11-22T10:00:00-06:00',
        estado: 'FINALIZADO',
        resultado: {
          golesLocal: 1,
          golesVisitante: 1,
          penalesLocal: 4,
          penalesVisitante: 3,
          porDefault: false,
        },
      }),
      partido('p2', {
        inicio: '2026-11-22T12:00:00-06:00',
        equipoLocal: { id: 'eq-leones', nombre: 'Leones' },
        equipoVisitante: { id: 'eq-pumas', nombre: 'Pumas' },
        estado: 'FINALIZADO',
        resultado: {
          golesLocal: 3,
          golesVisitante: 0,
          penalesLocal: null,
          penalesVisitante: null,
          porDefault: true,
        },
      }),
      {
        id: 'e1',
        descanso: true,
        inicio: null,
        cancha: null,
        sede: null,
        equipoLocal: { id: 'eq-lobos', nombre: 'Lobos' },
        equipoVisitante: null,
        estado: null,
        resultado: null,
      },
    ],
  },
  {
    id: 'j2',
    numero: 2,
    faseFinal: false,
    fechaInicio: '2026-11-29',
    fechaFin: '2026-11-29',
    partidos: [partido('p3')],
  },
  { id: 'j3', numero: 3, faseFinal: false, fechaInicio: null, fechaFin: null, partidos: [] },
  {
    id: 'j4',
    numero: 1,
    faseFinal: true,
    fechaInicio: '2026-12-05',
    fechaFin: '2026-12-06',
    partidos: [],
  },
]

let jornadas = JORNADAS
let noPublicos: string[] = []

function noEncontrado(detail: string) {
  return new ApiError({ title: 'No encontrado', status: 404, detail, codigo: 'NO_ENCONTRADO' })
}

function simularApi() {
  get.mockImplementation(async (ruta: string) => {
    if (ruta === 'publico/temporada') {
      return TEMPORADA
    }
    const coincidencia = /^publico\/calendario\?grupoId=(.+)$/.exec(ruta)
    if (coincidencia) {
      const grupoId = coincidencia[1]
      if (noPublicos.includes(grupoId)) {
        throw noEncontrado('El grupo no existe o no es público.')
      }
      const respuesta: CalendarioPublico = {
        grupo: {
          id: grupoId,
          nombre: grupoId === GRUPO_A ? 'A' : 'B',
          categoria: { id: PRIMERA, nombre: 'Primera Fuerza' },
        },
        jornadas,
      }
      return respuesta
    }
    throw new Error(`Ruta no simulada: ${ruta}`)
  })
}

function Ubicacion() {
  const { search } = useLocation()

  return <output aria-label="Ubicación">{search}</output>
}

function montar(ruta = '/calendario') {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retryDelay: 0 } } })}>
      <MemoryRouter initialEntries={[ruta]}>
        <PortalCalendario />
        <Ubicacion />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const ubicacion = () => screen.getByRole('status', { name: 'Ubicación' })
const lista = () => screen.findByRole('list', { name: 'Jornadas del calendario' })
const jornada = (nombre: string) => screen.getByRole('region', { name: nombre })

describe('PortalCalendario', () => {
  beforeEach(() => {
    /* Hoy es viernes 27 de noviembre de 2026 en Morelia: la jornada 1 ya pasó y la 2 es la actual. */
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date('2026-11-27T18:00:00Z'))
    get.mockReset()
    jornadas = JORNADAS
    noPublicos = []
    simularApi()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('B-26.2 · RF-085 · DEC-281: por omisión pide el primer grupo y lista las jornadas en orden', async () => {
    montar()

    const elemento = await lista()

    expect(get).toHaveBeenCalledWith(`publico/calendario?grupoId=${GRUPO_A}`)
    expect(
      screen.getByRole('heading', { level: 2, name: 'Primera Fuerza · Grupo A' }),
    ).toBeInTheDocument()
    expect(
      within(elemento)
        .getAllByRole('heading', { level: 3 })
        .map((titulo) => titulo.textContent),
    ).toEqual(['Jornada 1', 'Jornada 2', 'Jornada 3', 'Fase final · Jornada 1'])
    expect(within(jornada('Jornada 1')).getByText('21 – 22 nov 2026')).toBeInTheDocument()
    expect(within(jornada('Jornada 2')).getByText('29 nov 2026')).toBeInTheDocument()
    expect(within(jornada('Fase final · Jornada 1')).getByText('5 – 6 dic 2026')).toBeInTheDocument()
  })

  it('B-26.2 · RF-085: partido con hora, equipos, cancha, sede y estado; jornada sin fechas ni partidos', async () => {
    montar()
    await lista()

    const segunda = jornada('Jornada 2')
    expect(within(segunda).getByText('10:00')).toBeInTheDocument()
    expect(within(segunda).getByText('Halcones')).toBeInTheDocument()
    expect(within(segunda).getByText('vs.')).toBeInTheDocument()
    expect(within(segunda).getByText('Cancha 2 · Unidad Deportiva Morelos')).toBeInTheDocument()
    expect(within(segunda).getByText('Programado')).toBeInTheDocument()

    const tercera = jornada('Jornada 3')
    expect(within(tercera).getByText('Esta jornada aún no tiene partidos publicados.')).toBeInTheDocument()
    expect(within(tercera).queryByText(/nov 2026/)).not.toBeInTheDocument()
  })

  it('B-26.2 · RF-085 · RF-037: marcador con penales, «Por default» y descanso al final', async () => {
    montar()
    await lista()

    const primera = jornada('Jornada 1')
    expect(
      within(primera).getByText('Resultado: Halcones 1, Toros 1, penales 4 a 3'),
    ).toBeInTheDocument()
    expect(within(primera).getByText('Penales 4 – 3')).toBeInTheDocument()
    expect(
      within(primera).getByText('Resultado: Leones 3, Pumas 0, por default'),
    ).toBeInTheDocument()
    expect(within(primera).getAllByText('Por default')).toHaveLength(1)
    expect(within(primera).getByText('2 partidos')).toBeInTheDocument()

    const textos = within(primera).getAllByRole('listitem').map((item) => item.textContent)
    expect(textos.at(-1)).toBe('Descansa: Lobos')
  })

  it('B-26.2 · DEC-281: marca la jornada actual y enlaza a su ancla', async () => {
    montar()
    await lista()

    const actual = jornada('Jornada 2')
    expect(within(actual).getByText('Jornada actual')).toBeInTheDocument()
    expect(screen.getAllByText('Jornada actual')).toHaveLength(1)
    expect(screen.getByRole('link', { name: 'Ir a la jornada actual' })).toHaveAttribute(
      'href',
      `#${actual.id}`,
    )
    expect(screen.getByRole('link', { name: /Ver tabla de posiciones/ })).toHaveAttribute(
      'href',
      `/tabla?grupo=${GRUPO_A}`,
    )
  })

  it('B-26.2 · DEC-281: sin jornadas por venir no hay jornada actual', async () => {
    vi.setSystemTime(new Date('2026-12-20T18:00:00Z'))
    montar()
    await lista()

    expect(screen.queryByText('Jornada actual')).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Ir a la jornada actual' })).not.toBeInTheDocument()
  })

  it('B-26.2 · DEC-256: un grupo que ya no es público vuelve al primero con aviso', async () => {
    noPublicos = [GRUPO_B]
    montar(`/calendario?grupo=${GRUPO_B}`)

    expect(
      await screen.findByText('Ese grupo no está disponible; se muestra el primero de la categoría.'),
    ).toHaveAttribute('role', 'status')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`?grupo=${GRUPO_A}`))
    expect(get).toHaveBeenCalledWith(`publico/calendario?grupoId=${GRUPO_B}`)
    expect(
      await screen.findByRole('heading', { level: 2, name: 'Primera Fuerza · Grupo A' }),
    ).toBeInTheDocument()
  })

  it('B-26.2: grupo sin jornadas publicadas', async () => {
    jornadas = []
    montar()

    expect(
      await screen.findByText('Este grupo aún no tiene jornadas publicadas'),
    ).toBeInTheDocument()
  })

  it('B-26.2: categoría sin grupos no consulta el calendario', async () => {
    montar()
    await lista()
    get.mockClear()

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Categoría' }), 'Veteranos')

    expect(await screen.findByText('Esta categoría aún no tiene grupos')).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Grupo' })).toBeDisabled()
    expect(get).not.toHaveBeenCalled()
  })

  it('B-26.2 · DEC-257: sin temporada publicada lo dice y no pide el calendario', async () => {
    get.mockRejectedValue(noEncontrado('Sin temporada.'))
    montar()

    expect(await screen.findByText('Aún no hay una temporada publicada')).toBeInTheDocument()
    expect(
      screen.getByText('El calendario por jornada aparece cuando la Liga publica la temporada.'),
    ).toBeInTheDocument()
    expect(get).toHaveBeenCalledTimes(1)
  })
})

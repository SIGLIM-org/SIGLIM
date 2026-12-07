import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PortalResultados } from '@/features/portal/PortalResultados'
import type {
  EquipoPublico,
  ResultadoPublico,
  ResultadosPublicos,
  TemporadaPublica,
} from '@/features/portal/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get } = vi.hoisted(() => ({ get: vi.fn() }))

vi.mock('@/lib/api/cliente', () => ({ api: { get } }))

const PRIMERA = '11111111-1111-4111-8111-111111111111'
const GRUPO_A = '33333333-3333-4333-8333-333333333333'
const HALCONES = '55555555-5555-4555-8555-555555555555'
const TOROS = '66666666-6666-4666-8666-666666666666'
const LEONES = '88888888-8888-4888-8888-888888888888'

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
      grupos: [{ id: GRUPO_A, nombre: 'A' }],
    },
  ],
}

function resultado(
  datos: Partial<ResultadoPublico> & Pick<ResultadoPublico, 'partidoId' | 'inicio'>,
): ResultadoPublico {
  return {
    categoria: { id: PRIMERA, nombre: 'Primera Fuerza' },
    grupo: { id: GRUPO_A, nombre: 'A' },
    jornada: { numero: 3, faseFinal: false },
    equipoLocal: { id: HALCONES, nombre: 'Halcones' },
    equipoVisitante: { id: TOROS, nombre: 'Toros' },
    marcador: { golesLocal: 2, golesVisitante: 1, porDefault: false },
    version: 1,
    corregido: false,
    oficialDesde: '2026-11-29T13:05:00-06:00',
    ...datos,
  }
}

const RESULTADOS: ResultadoPublico[] = [
  resultado({ partidoId: 'r1', inicio: '2026-11-29T10:00:00-06:00' }),
  resultado({
    partidoId: 'r2',
    inicio: '2026-11-29T08:30:00-06:00',
    equipoLocal: { id: LEONES, nombre: 'Leones' },
    marcador: { golesLocal: 2, golesVisitante: 0, porDefault: true },
  }),
  resultado({
    partidoId: 'r3',
    inicio: '2026-11-28T16:00:00-06:00',
    equipoVisitante: { id: LEONES, nombre: 'Leones' },
    marcador: {
      golesLocal: 1,
      golesVisitante: 1,
      penalesLocal: 4,
      penalesVisitante: 3,
      porDefault: false,
    },
    version: 2,
    corregido: true,
  }),
]

const PUMAS = '99999999-9999-4999-8999-999999999999'

function equipoPublico(id: string, nombre: string): EquipoPublico {
  return {
    id,
    nombre,
    club: { id: `club-${nombre}`, nombre: `Club ${nombre}` },
    categoria: { id: PRIMERA, nombre: 'Primera Fuerza' },
    grupo: { id: GRUPO_A, nombre: 'A' },
  }
}

/** Equipos de `GET /publico/equipos`: Pumas no tiene resultados en el rango (DEC-284). */
const EQUIPOS: EquipoPublico[] = [
  equipoPublico(HALCONES, 'Halcones'),
  equipoPublico(LEONES, 'Leones'),
  equipoPublico(PUMAS, 'Pumas'),
  equipoPublico(TOROS, 'Toros'),
]

function simularApi(resultados: ResultadoPublico[] = RESULTADOS) {
  get.mockImplementation(async (ruta: string) => {
    if (ruta === 'publico/temporada') {
      return TEMPORADA
    }
    if (ruta.startsWith('publico/equipos')) {
      return EQUIPOS
    }
    if (ruta.startsWith('publico/resultados')) {
      const parametros = new URLSearchParams(ruta.split('?')[1] ?? '')
      const respuesta: ResultadosPublicos = {
        desde: parametros.get('desde') ?? '2026-11-24',
        hasta: parametros.get('hasta') ?? '2026-11-30',
        resultados,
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

function montar(ruta = '/resultados') {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retryDelay: 0 } } })}>
      <MemoryRouter initialEntries={[ruta]}>
        <PortalResultados />
        <Ubicacion />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const ubicacion = () => screen.getByRole('status', { name: 'Ubicación' })
const lista = () => screen.findByRole('list', { name: 'Resultados por día' })

describe('PortalResultados', () => {
  beforeEach(() => {
    get.mockReset()
    simularApi()
  })

  it('H-19.2 · RF-083 · DEC-253: sin parámetros pide el rango por omisión y muestra el de la respuesta', async () => {
    montar()

    await lista()

    expect(get).toHaveBeenCalledWith('publico/resultados')
    expect(screen.getByText('24 – 30 nov 2026')).toBeInTheDocument()
    expect(screen.getByText('3 resultados oficiales')).toHaveAttribute('aria-live', 'polite')
    expect(screen.getByRole('button', { name: 'Esta semana' })).toBeDisabled()
    expect(
      screen.getByRole('heading', { level: 1, name: 'Resultados oficiales' }),
    ).toBeInTheDocument()
  })

  it('H-19.2 · RF-083: agrupa por día con el marcador legible completo', async () => {
    montar()

    const dias = await lista()

    expect(
      within(dias).getByRole('heading', { level: 3, name: 'Domingo 29 de noviembre' }),
    ).toBeInTheDocument()
    expect(
      within(dias).getByRole('heading', { level: 3, name: 'Sábado 28 de noviembre' }),
    ).toBeInTheDocument()
    expect(within(dias).getByText('Halcones 2, Toros 1')).toBeInTheDocument()
    expect(within(dias).getByText('Halcones 1, Leones 1')).toBeInTheDocument()
    expect(within(dias).getByText('10:00')).toBeInTheDocument()
    expect(within(dias).getAllByText('Primera Fuerza · Grupo A')).toHaveLength(3)
    expect(within(dias).getAllByText('Jornada 3')).toHaveLength(3)
  })

  it('H-19.2 · RF-083 · RF-052: «Por default», penales y «Corregido por resolución»', async () => {
    montar()

    const dias = await lista()

    expect(within(dias).getAllByText('Por default')).toHaveLength(1)
    expect(within(dias).getByText('Penales 4 – 3')).toBeInTheDocument()
    expect(within(dias).getAllByText('Corregido por resolución')).toHaveLength(1)
  })

  it('H-19.2 · DEC-253: las flechas mueven el rango 7 días y «Esta semana» vuelve al de omisión', async () => {
    montar()
    await lista()

    await userEvent.click(screen.getByRole('button', { name: 'Semana anterior' }))
    await waitFor(() =>
      expect(ubicacion()).toHaveTextContent('?desde=2026-11-17&hasta=2026-11-23'),
    )
    await waitFor(() =>
      expect(get).toHaveBeenCalledWith('publico/resultados?desde=2026-11-17&hasta=2026-11-23'),
    )
    expect(await screen.findByText('17 – 23 nov 2026')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Semana siguiente' }))
    await userEvent.click(screen.getByRole('button', { name: 'Semana siguiente' }))
    await waitFor(() =>
      expect(ubicacion()).toHaveTextContent('?desde=2026-12-01&hasta=2026-12-07'),
    )

    await userEvent.click(screen.getByRole('button', { name: 'Esta semana' }))
    await waitFor(() => expect(ubicacion()).toHaveTextContent(/^$/))
  })

  it('B-26.2 · RF-089 · DEC-284: las opciones de equipo vienen de /publico/equipos, aunque no tengan resultados', async () => {
    montar()
    await lista()

    const equipo = screen.getByRole('combobox', { name: 'Equipo' })
    await waitFor(() =>
      expect(within(equipo).getAllByRole('option').map((opcion) => opcion.textContent)).toEqual([
        'Todos los equipos',
        'Halcones',
        'Leones',
        'Pumas',
        'Toros',
      ]),
    )
    expect(get).toHaveBeenCalledWith('publico/equipos')

    await userEvent.selectOptions(equipo, 'Leones')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`equipo=${LEONES}`))
    expect(get).toHaveBeenCalledWith(`publico/resultados?equipoId=${LEONES}`)
  })

  it('H-19.2 · VAL-014: sin resultados muestra el estado vacío y el total en cero', async () => {
    simularApi([])
    montar()

    expect(await screen.findByText('No hay resultados oficiales en estas fechas')).toBeInTheDocument()
    expect(screen.getByText('0 resultados oficiales')).toBeInTheDocument()
  })

  it('H-19.2 · DEC-257: sin temporada publicada lo dice y no pide resultados', async () => {
    get.mockRejectedValue(
      new ApiError({ title: 'No encontrado', status: 404, detail: 'Sin temporada.', codigo: 'NO_ENCONTRADO' }),
    )
    montar()

    expect(await screen.findByText('Aún no hay una temporada publicada')).toBeInTheDocument()
    expect(get).toHaveBeenCalledTimes(1)
    expect(screen.getByRole('heading', { name: 'Qué encontrarás en los resultados' })).toBeInTheDocument()
  })
})

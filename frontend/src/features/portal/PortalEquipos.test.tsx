import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PortalEquipos } from '@/features/portal/PortalEquipos'
import type { EquipoPublico, ReferenciaPublica, TemporadaPublica } from '@/features/portal/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get } = vi.hoisted(() => ({ get: vi.fn() }))

vi.mock('@/lib/api/cliente', () => ({ api: { get } }))

const PRIMERA = '11111111-1111-4111-8111-111111111111'
const VETERANOS = '22222222-2222-4222-8222-222222222222'
const GRUPO_A = '33333333-3333-4333-8333-333333333333'
const GRUPO_B = '44444444-4444-4444-8444-444444444444'
const GRUPO_V = '55555555-5555-4555-8555-555555555555'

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
    {
      id: VETERANOS,
      nombre: 'Veteranos',
      tipo: 'VETERANOS',
      orden: 2,
      grupos: [{ id: GRUPO_V, nombre: 'Único' }],
    },
  ],
}

const CATEGORIAS: Record<string, string> = { [PRIMERA]: 'Primera Fuerza', [VETERANOS]: 'Veteranos' }

function equipo(nombre: string, categoriaId: string, grupo: ReferenciaPublica): EquipoPublico {
  return {
    id: `eq-${nombre}`,
    nombre,
    club: { id: `club-${nombre}`, nombre: `Club ${nombre}` },
    categoria: { id: categoriaId, nombre: CATEGORIAS[categoriaId] },
    grupo,
  }
}

const A = { id: GRUPO_A, nombre: 'A' }
const B = { id: GRUPO_B, nombre: 'B' }
const V = { id: GRUPO_V, nombre: 'Único' }

/** En el orden del backend: categoría, nombre del equipo y grupo. */
const EQUIPOS: EquipoPublico[] = [
  equipo('Halcones', PRIMERA, A),
  equipo('Leones', PRIMERA, B),
  equipo('Toros', PRIMERA, A),
  equipo('Lobos', VETERANOS, V),
]

let equipos = EQUIPOS

function simularApi() {
  get.mockImplementation(async (ruta: string) => {
    if (ruta === 'publico/temporada') {
      return TEMPORADA
    }
    if (ruta.startsWith('publico/equipos')) {
      const parametros = new URLSearchParams(ruta.split('?')[1] ?? '')
      return equipos.filter(
        ({ categoria, grupo }) =>
          (!parametros.get('categoriaId') || categoria.id === parametros.get('categoriaId')) &&
          (!parametros.get('grupoId') || grupo.id === parametros.get('grupoId')),
      )
    }
    throw new Error(`Ruta no simulada: ${ruta}`)
  })
}

function Ubicacion() {
  const { search } = useLocation()

  return <output aria-label="Ubicación">{search}</output>
}

function montar(ruta = '/equipos') {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retryDelay: 0 } } })}>
      <MemoryRouter initialEntries={[ruta]}>
        <PortalEquipos />
        <Ubicacion />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const ubicacion = () => screen.getByRole('status', { name: 'Ubicación' })

describe('PortalEquipos', () => {
  beforeEach(() => {
    get.mockReset()
    equipos = EQUIPOS
    simularApi()
  })

  it('B-26.2 · RF-088 · DEC-283: agrupa por categoría y grupo con el club de cada equipo', async () => {
    montar()

    const primera = await screen.findByRole('region', { name: 'Primera Fuerza' })
    expect(get).toHaveBeenCalledWith('publico/equipos')
    expect(
      screen.getAllByRole('heading', { level: 3 }).map((titulo) => titulo.textContent),
    ).toEqual(['Primera Fuerza', 'Veteranos'])
    expect(
      within(primera)
        .getAllByRole('heading', { level: 4 })
        .map((titulo) => titulo.textContent),
    ).toEqual(['Grupo A', 'Grupo B'])

    const grupoA = within(primera).getByRole('region', { name: 'Grupo A' })
    expect(within(grupoA).getAllByRole('listitem').map((item) => item.textContent)).toEqual([
      'HalconesClub: Club Halcones',
      'TorosClub: Club Toros',
    ])
    expect(within(grupoA).getByText('2 equipos')).toBeInTheDocument()
    expect(screen.queryByText(/folio|afiliad/i)).not.toBeInTheDocument()
  })

  it('B-26.2 · DEC-283: los filtros de categoría y grupo van a la URL y a la petición', async () => {
    montar()
    await screen.findByRole('region', { name: 'Primera Fuerza' })

    expect(screen.getByRole('combobox', { name: 'Grupo' })).toBeDisabled()
    await userEvent.selectOptions(
      screen.getByRole('combobox', { name: 'Categoría' }),
      'Primera Fuerza',
    )
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`?categoria=${PRIMERA}`))
    expect(get).toHaveBeenCalledWith(`publico/equipos?categoriaId=${PRIMERA}`)

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Grupo' }), 'Grupo B')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`grupo=${GRUPO_B}`))
    expect(get).toHaveBeenCalledWith(`publico/equipos?categoriaId=${PRIMERA}&grupoId=${GRUPO_B}`)
    expect(await screen.findByText('Leones')).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByText('Halcones')).not.toBeInTheDocument())

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Categoría' }), 'Veteranos')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`?categoria=${VETERANOS}`))
    expect(ubicacion()).not.toHaveTextContent('grupo=')
  })

  it('B-26.2: categoría sin equipos', async () => {
    equipos = []
    montar(`/equipos?categoria=${VETERANOS}`)

    expect(
      await screen.findByText('No hay equipos registrados en esta categoría'),
    ).toBeInTheDocument()
  })

  it('B-26.2 · DEC-257: sin temporada publicada lo dice y no pide equipos', async () => {
    get.mockRejectedValue(
      new ApiError({
        title: 'No encontrado',
        status: 404,
        detail: 'Sin temporada.',
        codigo: 'NO_ENCONTRADO',
      }),
    )
    montar()

    expect(await screen.findByText('Aún no hay una temporada publicada')).toBeInTheDocument()
    expect(
      screen.getByText('El directorio de equipos aparece cuando la Liga publica la temporada.'),
    ).toBeInTheDocument()
    expect(get).toHaveBeenCalledTimes(1)
  })
})

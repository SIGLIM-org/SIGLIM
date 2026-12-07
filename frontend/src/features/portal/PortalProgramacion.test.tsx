import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  formatearDiaLargo,
  semanaActual,
  semanaSiguiente,
  sumarDias,
} from '@/features/canchas/fechas'
import { PortalProgramacion } from '@/features/portal/PortalProgramacion'
import type {
  EquipoPublico,
  PartidoPublico,
  ProgramacionPublica,
  TemporadaPublica,
} from '@/features/portal/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get } = vi.hoisted(() => ({ get: vi.fn() }))

vi.mock('@/lib/api/cliente', () => ({ api: { get } }))

const PRIMERA = '11111111-1111-4111-8111-111111111111'
const VETERANOS = '22222222-2222-4222-8222-222222222222'
const GRUPO_A = '33333333-3333-4333-8333-333333333333'
const GRUPO_V = '44444444-4444-4444-8444-444444444444'
const HALCONES = '55555555-5555-4555-8555-555555555555'
const TOROS = '66666666-6666-4666-8666-666666666666'

const TEMPORADA: TemporadaPublica = {
  id: '77777777-7777-4777-8777-777777777777',
  nombre: '2026',
  estado: 'ACTIVA',
  fechaInicio: '2026-08-01',
  fechaFin: '2027-01-31',
  parametrosDemo: true,
  categorias: [
    {
      id: PRIMERA,
      nombre: 'Primera Fuerza',
      tipo: 'LIBRE',
      orden: 1,
      grupos: [{ id: GRUPO_A, nombre: 'A' }],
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

const lunes = semanaActual()
const domingo = sumarDias(lunes, 6)
const sabado = sumarDias(lunes, 5)

function partido(datos: Partial<PartidoPublico> & Pick<PartidoPublico, 'id' | 'inicio'>): PartidoPublico {
  return {
    estado: 'PROGRAMADO',
    categoria: { id: PRIMERA, nombre: 'Primera Fuerza' },
    grupo: { id: GRUPO_A, nombre: 'A' },
    jornada: { numero: 3, faseFinal: false },
    equipoLocal: { id: HALCONES, nombre: 'Halcones' },
    equipoVisitante: { id: TOROS, nombre: 'Toros' },
    cancha: { nombre: 'Cancha 2' },
    sede: 'Unidad Deportiva Morelos',
    ...datos,
  }
}

const PARTIDOS: PartidoPublico[] = [
  partido({ id: 'p1', inicio: `${sabado}T10:00:00-06:00` }),
  partido({
    id: 'p2',
    inicio: `${sabado}T12:00:00-06:00`,
    estado: 'REPROGRAMADO',
    cancha: { nombre: 'Cancha Norte' },
    sede: undefined,
    equipoLocal: { id: TOROS, nombre: 'Toros' },
    equipoVisitante: { id: HALCONES, nombre: 'Halcones' },
    jornada: { numero: 1, faseFinal: true },
  }),
  partido({ id: 'p3', inicio: `${domingo}T09:30:00-06:00`, estado: 'SUSPENDIDO' }),
]

let partidos: PartidoPublico[] = PARTIDOS

/** Equipos de `GET /publico/equipos` (DEC-284). */
const EQUIPOS: EquipoPublico[] = [
  {
    id: HALCONES,
    nombre: 'Halcones',
    club: { id: 'club-halcones', nombre: 'Club Halcones' },
    categoria: { id: PRIMERA, nombre: 'Primera Fuerza' },
    grupo: { id: GRUPO_A, nombre: 'A' },
  },
  {
    id: TOROS,
    nombre: 'Toros',
    club: { id: 'club-toros', nombre: 'Club Toros' },
    categoria: { id: PRIMERA, nombre: 'Primera Fuerza' },
    grupo: { id: GRUPO_A, nombre: 'A' },
  },
]

function simularApi() {
  get.mockImplementation(async (ruta: string) => {
    if (ruta === 'publico/temporada') {
      return TEMPORADA
    }
    if (ruta.startsWith('publico/equipos')) {
      const parametros = new URLSearchParams(ruta.split('?')[1] ?? '')
      return EQUIPOS.filter(
        ({ categoria, grupo }) =>
          (!parametros.get('categoriaId') || categoria.id === parametros.get('categoriaId')) &&
          (!parametros.get('grupoId') || grupo.id === parametros.get('grupoId')),
      )
    }
    if (ruta.startsWith('publico/programacion?')) {
      const parametros = new URLSearchParams(ruta.split('?')[1])
      const respuesta: ProgramacionPublica = {
        desde: parametros.get('desde') ?? lunes,
        hasta: parametros.get('hasta') ?? domingo,
        partidos,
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

function montar(ruta = '/') {
  const clienteConsultas = new QueryClient({
    defaultOptions: { queries: { retryDelay: 0 } },
  })

  render(
    <QueryClientProvider client={clienteConsultas}>
      <MemoryRouter initialEntries={[ruta]}>
        <PortalProgramacion />
        <Ubicacion />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const ubicacion = () => screen.getByRole('status', { name: 'Ubicación' })
const peticionesProgramacion = () =>
  get.mock.calls
    .map(([ruta]) => ruta as string)
    .filter((ruta) => ruta.startsWith('publico/programacion'))
const lista = () => screen.findByRole('list', { name: 'Partidos por día' })

describe('PortalProgramacion', () => {
  beforeEach(() => {
    get.mockReset()
    partidos = PARTIDOS
    simularApi()
  })

  it('H-19.2 · RF-082: pide la semana actual y agrupa por día y cancha', async () => {
    montar()

    const dias = await lista()

    expect(get).toHaveBeenCalledWith('publico/temporada')
    expect(get).toHaveBeenCalledWith(`publico/programacion?desde=${lunes}&hasta=${domingo}`)
    expect(screen.getByText('Temporada 2026')).toBeInTheDocument()
    expect(
      screen.getByRole('heading', { level: 1, name: 'Programación de la semana' }),
    ).toBeInTheDocument()

    const sabadoTitulo = within(dias).getByRole('heading', {
      level: 3,
      name: formatearDiaLargo(sabado),
    })
    expect(sabadoTitulo).toBeInTheDocument()
    expect(
      within(dias).getByRole('heading', { level: 3, name: formatearDiaLargo(domingo) }),
    ).toBeInTheDocument()
    expect(within(dias).getByText('2 partidos')).toBeInTheDocument()
    expect(within(dias).getByText('1 partido')).toBeInTheDocument()

    expect(within(dias).getAllByRole('heading', { level: 4, name: 'Cancha 2' })).toHaveLength(2)
    expect(within(dias).getByRole('heading', { level: 4, name: 'Cancha Norte' })).toBeInTheDocument()
    expect(within(dias).getAllByText('Unidad Deportiva Morelos').length).toBeGreaterThan(0)

    expect(within(dias).getByText('10:00')).toHaveAttribute(
      'datetime',
      `${sabado}T10:00:00-06:00`,
    )
    expect(within(dias).getAllByText('Primera Fuerza · Grupo A')).toHaveLength(3)
    expect(within(dias).getAllByText('Jornada 3')).toHaveLength(2)
    expect(within(dias).getByText('Fase final')).toBeInTheDocument()
    expect(within(dias).getAllByText('Halcones')).toHaveLength(3)
    expect(within(dias).getAllByText('vs.')).toHaveLength(3)
    expect(within(dias).getByText('Programado')).toBeInTheDocument()
    expect(within(dias).getByText('Reprogramado')).toBeInTheDocument()
    expect(within(dias).getByText('Suspendido')).toBeInTheDocument()
  })

  it('H-19.2 · VAL-014: solo pinta lo que devuelve el backend', async () => {
    partidos = [PARTIDOS[0]]
    montar()

    const dias = await lista()

    expect(within(dias).getAllByRole('heading', { level: 3 })).toHaveLength(1)
    expect(within(dias).getAllByText('vs.')).toHaveLength(1)
    expect(within(dias).queryByText('Reprogramado')).not.toBeInTheDocument()
    expect(screen.queryByText('Sin jornada publicada')).not.toBeInTheDocument()
  })

  it('H-19.2 · VAL-014: sin partidos muestra el estado vacío', async () => {
    partidos = []
    montar()

    expect(
      await screen.findByText('No hay partidos publicados para esta semana'),
    ).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Limpiar filtros' })).toBeDisabled()
  })

  it('H-19.2 · RF-089 (criterio 3): los filtros cambian la URL y la petición', async () => {
    montar()
    await lista()

    await userEvent.selectOptions(
      screen.getByRole('combobox', { name: 'Categoría' }),
      'Primera Fuerza',
    )
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`categoria=${PRIMERA}`))
    expect(get).toHaveBeenCalledWith(
      `publico/programacion?desde=${lunes}&hasta=${domingo}&categoriaId=${PRIMERA}`,
    )

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Grupo' }), 'Grupo A')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`grupo=${GRUPO_A}`))
    expect(get).toHaveBeenCalledWith(
      `publico/programacion?desde=${lunes}&hasta=${domingo}&categoriaId=${PRIMERA}&grupoId=${GRUPO_A}`,
    )

    await waitFor(() =>
      expect(screen.getByRole('option', { name: 'Toros' })).toBeInTheDocument(),
    )
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Equipo' }), 'Toros')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`equipo=${TOROS}`))
    expect(get).toHaveBeenCalledWith(
      `publico/programacion?desde=${lunes}&hasta=${domingo}&categoriaId=${PRIMERA}&grupoId=${GRUPO_A}&equipoId=${TOROS}`,
    )

    await userEvent.selectOptions(
      screen.getByRole('combobox', { name: 'Categoría' }),
      'Veteranos',
    )
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`?categoria=${VETERANOS}`))
    expect(ubicacion()).not.toHaveTextContent('grupo=')
    expect(ubicacion()).not.toHaveTextContent('equipo=')

    await userEvent.click(screen.getByRole('button', { name: 'Limpiar filtros' }))
    await waitFor(() => expect(ubicacion()).toHaveTextContent(/^$/))
  })

  it('H-19.2 · DEC-254: con filtros y sin partidos ofrece limpiarlos', async () => {
    partidos = []
    montar(`/?categoria=${PRIMERA}`)

    expect(
      await screen.findByText('No hay partidos publicados para esta semana con estos filtros'),
    ).toBeInTheDocument()
    const limpiar = screen.getAllByRole('button', { name: 'Limpiar filtros' })
    await userEvent.click(limpiar[limpiar.length - 1])

    await waitFor(() => expect(ubicacion()).toHaveTextContent(/^$/))
  })

  it('H-19.2 · DEC-253: «Semana siguiente» pide la semana siguiente y pone ?semana', async () => {
    montar()
    await lista()

    await userEvent.click(screen.getByRole('button', { name: 'Semana siguiente' }))

    const siguiente = semanaSiguiente(lunes)
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`?semana=${siguiente}`))
    await waitFor(() =>
      expect(get).toHaveBeenCalledWith(
        `publico/programacion?desde=${siguiente}&hasta=${sumarDias(siguiente, 6)}`,
      ),
    )

    await userEvent.click(screen.getByRole('button', { name: 'Esta semana' }))
    await waitFor(() => expect(ubicacion()).toHaveTextContent(/^$/))
  })

  it('H-19.2 · DEC-252: ?semana inválida usa la semana actual', async () => {
    montar('/?semana=2026-02-30&categoria=no-es-uuid')
    await lista()

    expect(peticionesProgramacion()).toEqual([
      `publico/programacion?desde=${lunes}&hasta=${domingo}`,
    ])
  })

  it('H-19.2 · DEC-257: sin temporada publicada lo dice y no pide la programación', async () => {
    get.mockImplementation(async (ruta: string) => {
      if (ruta === 'publico/temporada') {
        throw new ApiError({
          title: 'No encontrado',
          status: 404,
          detail: 'No hay una temporada publicada.',
          codigo: 'NO_ENCONTRADO',
        })
      }
      throw new Error(`Ruta no simulada: ${ruta}`)
    })
    montar()

    expect(await screen.findByText('Aún no hay una temporada publicada')).toBeInTheDocument()
    expect(peticionesProgramacion()).toEqual([])
    expect(screen.queryByRole('button', { name: 'Semana siguiente' })).not.toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Explora el portal' })).toBeInTheDocument()
  })

  it('H-19.2 · DEC-257: un error 500 se muestra con reintento', async () => {
    let fallar = true
    get.mockImplementation(async (ruta: string) => {
      if (ruta === 'publico/temporada') {
        return TEMPORADA
      }
      if (fallar) {
        throw new ApiError({
          title: 'Error interno',
          status: 500,
          detail: 'No se pudo consultar la programación. Intenta de nuevo.',
          codigo: 'ERROR_INTERNO',
        })
      }
      return { desde: lunes, hasta: domingo, partidos: PARTIDOS }
    })
    montar()

    expect(
      await screen.findByText('No se pudo consultar la programación. Intenta de nuevo.'),
    ).toBeInTheDocument()

    fallar = false
    await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(await lista()).toBeInTheDocument()
  })

  it('H-19.2: conserva los accesos y la información del portal', async () => {
    montar()
    await lista()

    screen
      .getAllByRole('link', { name: /Consultar resultados/ })
      .forEach((enlace) => expect(enlace).toHaveAttribute('href', '/resultados'))
    screen
      .getAllByRole('link', { name: /Ver tabla de posiciones/ })
      .forEach((enlace) => expect(enlace).toHaveAttribute('href', '/tabla'))
    expect(screen.getByRole('link', { name: /Iniciar sesión/ })).toHaveAttribute('href', '/login')
    expect(screen.getByText(/Solo se publica información aprobada/)).toBeInTheDocument()
    expect(screen.queryByText(/tiempo real/i)).not.toBeInTheDocument()
    expect(
      screen.getByRole('heading', { name: 'Información oficial, paso a paso' }),
    ).toBeInTheDocument()
    expect(screen.getByText(/no publica datos personales/)).toBeInTheDocument()
  })
})

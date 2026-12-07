import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PortalTabla } from '@/features/portal/PortalTabla'
import type {
  EstadisticaJugadorPublica,
  FilaTablaPublica,
  TablaPublica,
  TemporadaPublica,
} from '@/features/portal/tipos'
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

function fila(posicion: number, nombre: string, dg: number, puntos: number): FilaTablaPublica {
  return {
    posicion,
    equipo: { id: `eq-${nombre}`, nombre },
    pj: 3,
    pg: 2,
    pe: 1,
    pp: 0,
    gf: 7,
    gc: 7 - dg,
    dg,
    puntos,
  }
}

const NOMBRES: Record<string, { categoria: string; grupo: string }> = {
  [GRUPO_A]: { categoria: 'Primera Fuerza', grupo: 'A' },
  [GRUPO_B]: { categoria: 'Primera Fuerza', grupo: 'B' },
  [GRUPO_V]: { categoria: 'Veteranos', grupo: 'Único' },
}

function estadistica(
  jugador: string,
  equipo: string,
  cambios: Partial<EstadisticaJugadorPublica> = {},
): EstadisticaJugadorPublica {
  return {
    jugador,
    equipo: { id: `eq-${equipo}`, nombre: equipo },
    partidos: 3,
    goles: 2,
    autogoles: 0,
    tarjetasAmarillas: 1,
    tarjetasRojas: 0,
    ...cambios,
  }
}

let noPublicos: string[] = []
let parametrosDemo = true
let filas: FilaTablaPublica[] = [
  fila(1, 'Halcones', 5, 7),
  fila(2, 'Toros', 0, 4),
  fila(2, 'Leones', 0, 4),
  fila(4, 'Pumas', -3, 1),
]

let jugadores: EstadisticaJugadorPublica[] = [
  estadistica('Ana Halcón', 'Halcones', { goles: 4, autogoles: 1, tarjetasAmarillas: 2 }),
  estadistica('Beto Toro', 'Toros'),
]

function simularApi() {
  get.mockImplementation(async (ruta: string) => {
    if (ruta === 'publico/temporada') {
      return TEMPORADA
    }
    const coincidencia = /^publico\/grupos\/([^/]+)\/tabla$/.exec(ruta)
    if (coincidencia) {
      const grupoId = coincidencia[1]
      if (noPublicos.includes(grupoId) || !NOMBRES[grupoId]) {
        throw new ApiError({
          title: 'No encontrado',
          status: 404,
          detail: 'El grupo no existe o no es público.',
          codigo: 'NO_ENCONTRADO',
        })
      }
      const respuesta: TablaPublica = {
        temporada: { id: TEMPORADA.id, nombre: TEMPORADA.nombre },
        categoria: { id: 'cat', nombre: NOMBRES[grupoId].categoria },
        grupo: { id: grupoId, nombre: NOMBRES[grupoId].grupo },
        parametrosDemo,
        filas,
      }
      return respuesta
    }
    const estadisticas = /^publico\/grupos\/([^/]+)\/estadisticas-jugador$/.exec(ruta)
    if (estadisticas) {
      const grupoId = estadisticas[1]
      if (noPublicos.includes(grupoId) || !NOMBRES[grupoId]) {
        throw new ApiError({
          title: 'No encontrado',
          status: 404,
          detail: 'El grupo no existe o no es público.',
          codigo: 'NO_ENCONTRADO',
        })
      }
      return {
        temporada: { id: TEMPORADA.id, nombre: TEMPORADA.nombre },
        categoria: { id: 'cat', nombre: NOMBRES[grupoId].categoria },
        grupo: { id: grupoId, nombre: NOMBRES[grupoId].grupo },
        jugadores,
      }
    }
    throw new Error(`Ruta no simulada: ${ruta}`)
  })
}

function Ubicacion() {
  const { search } = useLocation()

  return <output aria-label="Ubicación">{search}</output>
}

function montar(ruta = '/tabla') {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retryDelay: 0 } } })}>
      <MemoryRouter initialEntries={[ruta]}>
        <PortalTabla />
        <Ubicacion />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const ubicacion = () => screen.getByRole('status', { name: 'Ubicación' })
const tabla = () => screen.findByRole('table')

describe('PortalTabla', () => {
  beforeEach(() => {
    get.mockReset()
    noPublicos = []
    parametrosDemo = true
    filas = [fila(1, 'Halcones', 5, 7), fila(2, 'Toros', 0, 4), fila(2, 'Leones', 0, 4), fila(4, 'Pumas', -3, 1)]
    jugadores = [
      estadistica('Ana Halcón', 'Halcones', { goles: 4, autogoles: 1, tarjetasAmarillas: 2 }),
      estadistica('Beto Toro', 'Toros'),
    ]
    simularApi()
  })

  it('H-19.2 · RF-084 · DEC-256: por omisión pide el primer grupo de la primera categoría', async () => {
    montar()

    const elemento = await tabla()

    expect(get).toHaveBeenCalledWith(`publico/grupos/${GRUPO_A}/tabla`)
    expect(screen.getByRole('heading', { level: 2, name: 'Primera Fuerza · Grupo A' })).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Categoría' })).toHaveValue(PRIMERA)
    expect(screen.getByRole('combobox', { name: 'Grupo' })).toHaveValue(GRUPO_A)
    expect(within(elemento).getByText('Tabla de posiciones de Primera Fuerza · Grupo A')).toBeInTheDocument()
    expect(screen.getByText('Temporada 2026')).toBeInTheDocument()
  })

  it('H-19.2 · DEC-252: cambiar de grupo o de categoría cambia ?grupo y la petición', async () => {
    montar()
    await tabla()

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Grupo' }), 'Grupo B')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`?grupo=${GRUPO_B}`))
    await waitFor(() => expect(get).toHaveBeenCalledWith(`publico/grupos/${GRUPO_B}/tabla`))

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Categoría' }), 'Veteranos')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`?grupo=${GRUPO_V}`))
    expect(await screen.findByRole('heading', { level: 2, name: 'Veteranos · Grupo Único' })).toBeInTheDocument()
  })

  it('H-19.2 · DEC-256: columnas con abreviaturas, DG con signo, Pts en negritas y columnas ocultables', async () => {
    montar()
    const elemento = await tabla()

    const encabezados = within(elemento).getAllByRole('columnheader').map((th) => th.textContent)
    expect(encabezados).toEqual(['Pos', 'Equipo', 'PJ', 'PG', 'PE', 'PP', 'GF', 'GC', 'DG', 'Pts'])
    expect(within(elemento).getByTitle('Partidos jugados')).toHaveTextContent('PJ')
    expect(within(elemento).getByTitle('Diferencia de goles')).toHaveTextContent('DG')

    for (const abreviatura of ['PG', 'PE', 'PP', 'GF', 'GC']) {
      expect(within(elemento).getByRole('columnheader', { name: abreviatura })).toHaveClass(
        'hidden',
        'sm:table-cell',
      )
    }
    for (const abreviatura of ['Pos', 'Equipo', 'PJ', 'DG', 'Pts']) {
      expect(within(elemento).getByRole('columnheader', { name: abreviatura })).not.toHaveClass('hidden')
    }

    /* Celdas de datos: Pos, PJ, PG, PE, PP, GF, GC, DG y Pts (el equipo es el encabezado de la fila). */
    const celdas = (equipo: string) =>
      within(within(elemento).getByRole('row', { name: new RegExp(equipo) })).getAllByRole('cell')
    expect(celdas('Halcones')[7]).toHaveTextContent(/^\+5$/)
    expect(celdas('Pumas')[7]).toHaveTextContent(/^-3$/)
    expect(celdas('Toros')[7]).toHaveTextContent(/^0$/)
    expect(celdas('Halcones')[8]).toHaveTextContent(/^7$/)
    expect(celdas('Halcones')[8]).toHaveClass('font-bold')
  })

  it('H-19.2 · DEC-256: las posiciones compartidas se marcan «Empate»', async () => {
    montar()
    const elemento = await tabla()

    expect(within(elemento).getAllByText('Empate')).toHaveLength(2)
    expect(within(within(elemento).getByRole('row', { name: /Toros/ })).getByText('Empate')).toBeInTheDocument()
    expect(within(within(elemento).getByRole('row', { name: /Halcones/ })).queryByText('Empate')).not.toBeInTheDocument()
  })

  it('H-19.2 · DEC-72: con parámetros de demostración se rotula «No oficial»', async () => {
    montar()
    await tabla()

    expect(screen.getByText('No oficial')).toBeInTheDocument()
    expect(
      screen.getByText('Valores de demostración hasta que la Liga confirme su reglamento.'),
    ).toBeInTheDocument()
    expect(screen.getByText(/La tabla y las estadísticas son indicadores calculados/)).toBeInTheDocument()
  })

  it('H-19.2 · DEC-72: con parámetros oficiales no hay rótulo', async () => {
    parametrosDemo = false
    montar()
    await tabla()

    expect(screen.queryByText('No oficial')).not.toBeInTheDocument()
  })

  it('H-19.2 · DEC-256: sin filas muestra el estado vacío', async () => {
    filas = []
    montar()

    expect(await screen.findByText('Este grupo aún no tiene resultados oficiales')).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('H-19.2 · DEC-256: un grupo que ya no es público vuelve al primero de la categoría con aviso', async () => {
    noPublicos = [GRUPO_B]
    montar(`/tabla?grupo=${GRUPO_B}`)

    expect(
      await screen.findByText('Ese grupo no está disponible; se muestra el primero de la categoría.'),
    ).toHaveAttribute('role', 'status')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`?grupo=${GRUPO_A}`))
    expect(get).toHaveBeenCalledWith(`publico/grupos/${GRUPO_B}/tabla`)
    expect(await screen.findByRole('heading', { level: 2, name: 'Primera Fuerza · Grupo A' })).toBeInTheDocument()
  })

  it('H-19.2 · DEC-252: un ?grupo sin formato UUID se ignora sin aviso', async () => {
    montar('/tabla?grupo=viejo')
    await tabla()

    expect(get).toHaveBeenCalledWith(`publico/grupos/${GRUPO_A}/tabla`)
    expect(screen.queryByText(/Ese grupo no está disponible/)).not.toBeInTheDocument()
  })

  it('H-19.2 · DEC-257: sin temporada publicada lo dice y no pide tablas', async () => {
    get.mockRejectedValue(
      new ApiError({ title: 'No encontrado', status: 404, detail: 'Sin temporada.', codigo: 'NO_ENCONTRADO' }),
    )
    montar()

    expect(await screen.findByText('Aún no hay una temporada publicada')).toBeInTheDocument()
    expect(get).toHaveBeenCalledTimes(1)
    expect(screen.queryByRole('combobox', { name: 'Categoría' })).not.toBeInTheDocument()
  })

  it('B-17.2 · RF-145 · DEC-273: la pestaña Jugadores pide el goleo del grupo y avisa que solo salen quienes dieron consentimiento', async () => {
    montar()
    await tabla()

    /* La otra pestaña no se pide hasta abrirla. */
    expect(get).not.toHaveBeenCalledWith(`publico/grupos/${GRUPO_A}/estadisticas-jugador`)

    await userEvent.click(screen.getByRole('tab', { name: 'Jugadores' }))

    const goleo = await screen.findByRole('table', {
      name: 'Goleo y disciplina de Primera Fuerza · Grupo A',
    })
    expect(get).toHaveBeenCalledWith(`publico/grupos/${GRUPO_A}/estadisticas-jugador`)

    const nombres = within(goleo)
      .getAllByRole('rowheader')
      .map((celda) => celda.textContent)
    expect(nombres[0]).toContain('Ana Halcón')
    expect(nombres[1]).toContain('Beto Toro')

    for (const abreviatura of ['PJ', 'G', 'AG', 'TA', 'TR']) {
      expect(within(goleo).getByRole('columnheader', { name: abreviatura })).toBeInTheDocument()
    }
    expect(
      screen.getByText(/Solo se muestran los jugadores que autorizaron la difusión de sus datos/),
    ).toBeInTheDocument()
    expect(screen.getByText(/Las cifras son indicadores calculados/)).toBeInTheDocument()
  })

  it('B-17.3 · RNF-012: dos homónimos del mismo equipo se muestran los dos, sin claves repetidas', async () => {
    const error = vi.spyOn(console, 'error').mockImplementation(() => {})
    jugadores = [
      estadistica('Ana Halcón', 'Halcones', { goles: 2 }),
      estadistica('Ana Halcón', 'Halcones', { goles: 1 }),
    ]
    montar()
    await tabla()

    await userEvent.click(screen.getByRole('tab', { name: 'Jugadores' }))

    const goleo = await screen.findByRole('table', { name: /Goleo y disciplina/ })
    expect(within(goleo).getAllByRole('rowheader', { name: /Ana Halcón/ })).toHaveLength(2)
    expect(error.mock.calls.flat().join(' ')).not.toMatch(/same key/)
    error.mockRestore()
  })

  it('B-17.2 · RF-145 · DEC-273: sin jugadores con difusión autorizada lo explica en vez de mostrar la lista', async () => {
    jugadores = []
    montar()
    await tabla()

    await userEvent.click(screen.getByRole('tab', { name: 'Jugadores' }))

    expect(
      await screen.findByText(
        'Ningún jugador de este grupo autorizó la difusión de sus estadísticas',
      ),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('table', { name: /Goleo y disciplina/ }),
    ).not.toBeInTheDocument()
  })
})

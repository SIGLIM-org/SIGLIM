import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PantallaTablaPosiciones } from '@/features/partidos/tabla/PantallaTablaPosiciones'
import type { FilaTabla, FotoTabla, TablaGuardada, TablaPosiciones } from '@/features/partidos/tabla/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get, post, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-presidente', nombreMostrado: 'Presidente', correo: null },
      asignaciones: [],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get, post } }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({ useSesionActual: () => sesion }))

const CONSULTAR = ['partidos.partido:CONSULTAR', 'temporadas.temporada:CONSULTAR']
const SORTEO = 'partidos.sorteo:REGISTRAR'
const RUTA = '/app/partidos/tabla'

const TEMPORADAS = {
  contenido: [
    { id: 't-cerrada', nombre: 'Temporada 2030', estado: 'CERRADA' },
    { id: 't-activa', nombre: 'Temporada 2031', estado: 'ACTIVA' },
  ],
  pagina: 0,
  tamano: 100,
  totalElementos: 2,
  totalPaginas: 1,
}

const CATEGORIAS = [
  {
    id: 'ct1',
    categoria: { id: 'c1', nombre: 'Libre Primera', tipo: 'LIBRE', orden: 1 },
    diasJuego: [6],
    grupos: [
      { id: 'g-a', nombre: 'A', equipos: 4 },
      { id: 'g-b', nombre: 'B', equipos: 4 },
    ],
  },
]

function fila(equipo: string, nombre: string, cambios: Partial<FilaTabla> = {}): FilaTabla {
  return {
    posicion: 1,
    equipo: { id: equipo, nombre },
    pj: 3,
    pg: 1,
    pe: 1,
    pp: 1,
    gf: 2,
    gc: 2,
    dg: 0,
    puntos: 4,
    expulsiones: 0,
    definidoPor: null,
    ordenSorteo: null,
    indicadores: { efectividad: 44.4 },
    ...cambios,
  }
}

/** El conjunto de `prueba_tabla.sql`: Zeta, Alfa y Beta en triple empate total; Delta sin jugar. */
function tabla(cambios: Partial<TablaPosiciones> = {}): TablaPosiciones {
  return {
    grupo: { id: 'g-a', nombre: 'A' },
    temporada: { id: 't-activa', nombre: 'Temporada 2031' },
    categoria: { id: 'c1', nombre: 'Libre Primera' },
    parametros: {
      version: 3,
      esDemo: true,
      puntosVictoria: 3,
      puntosEmpate: 1,
      puntosDerrota: 0,
      criteriosDesempate: ['PUNTOS', 'DIFERENCIA_GOLES', 'GOLES_FAVOR', 'ENFRENTAMIENTO_DIRECTO', 'MENOS_EXPULSIONES', 'SORTEO'],
      admiteSorteo: true,
    },
    filas: [
      fila('e-zeta', 'Zeta', { puntos: 3, pg: 1, pe: 0, pp: 1, gf: 1, gc: 1, indicadores: { efectividad: 50 } }),
      fila('e-alfa', 'Alfa', { puntos: 3, pg: 1, pe: 0, pp: 1, gf: 1, gc: 1, indicadores: { efectividad: 50 } }),
      fila('e-beta', 'Beta', { puntos: 3, pg: 1, pe: 0, pp: 1, gf: 1, gc: 1, indicadores: { efectividad: 50 } }),
      fila('e-delta', 'Delta', { posicion: 4, pj: 0, pg: 0, pe: 0, pp: 0, gf: 0, gc: 0, puntos: 0, indicadores: { efectividad: null } }),
    ],
    empatesPendientes: [
      {
        posicion: 1,
        equipos: [
          { id: 'e-zeta', nombre: 'Zeta' },
          { id: 'e-alfa', nombre: 'Alfa' },
          { id: 'e-beta', nombre: 'Beta' },
        ],
      },
    ],
    ...cambios,
  }
}

/** Después del sorteo Beta, Zeta, Alfa: cada uno en su lugar y sin empates pendientes. */
const RESUELTA = tabla({
  filas: [
    fila('e-beta', 'Beta', { posicion: 1, puntos: 3, ordenSorteo: 1, definidoPor: 'SORTEO' }),
    fila('e-zeta', 'Zeta', { posicion: 2, puntos: 3, ordenSorteo: 2, definidoPor: 'SORTEO' }),
    fila('e-alfa', 'Alfa', { posicion: 3, puntos: 3, ordenSorteo: 3, definidoPor: 'SORTEO' }),
    fila('e-delta', 'Delta', { posicion: 4, pj: 0, puntos: 0, indicadores: { efectividad: null } }),
  ],
  empatesPendientes: [],
})

const FOTOS: FotoTabla[] = [
  { jornada: { id: 'j-1', numero: 1 }, generadaEn: '2026-11-24T18:00:00-06:00' },
  { jornada: { id: 'j-2', numero: 2 }, generadaEn: '2026-12-01T10:00:00-06:00' },
]

function foto(numero: number, cambios: Partial<TablaPosiciones> = {}): TablaGuardada {
  return {
    jornada: { id: `j-${numero}`, numero },
    generadaEn: numero === 1 ? '2026-11-24T18:00:00-06:00' : '2026-12-01T10:00:00-06:00',
    tabla: tabla(cambios),
  }
}

/** La jornada 1 se cerró con Alfa arriba y sin empates; la 2 conserva el triple empate. */
const GUARDADAS: Record<string, TablaGuardada> = {
  'j-1': foto(1, {
    filas: [
      fila('e-alfa', 'Alfa', { posicion: 1, puntos: 6, pg: 2, pe: 0, pp: 0 }),
      fila('e-beta', 'Beta', { posicion: 2, puntos: 0, pg: 0, pe: 0, pp: 2 }),
    ],
    empatesPendientes: [],
  }),
  'j-2': foto(2),
}

function responder(
  respuesta: TablaPosiciones | ApiError = tabla(),
  fotos: FotoTabla[] = FOTOS,
  errorGuardada?: ApiError,
) {
  get.mockImplementation((ruta: string) => {
    if (ruta.startsWith('temporadas?')) {
      return Promise.resolve(TEMPORADAS)
    }
    if (ruta.includes('/categorias')) {
      return Promise.resolve(CATEGORIAS)
    }
    if (ruta.endsWith('/tabla/historial')) {
      return Promise.resolve(fotos)
    }
    if (ruta.startsWith('jornadas/')) {
      if (errorGuardada) {
        return Promise.reject(errorGuardada)
      }
      const jornadaId = ruta.split('/')[1]
      return Promise.resolve(GUARDADAS[jornadaId] ?? GUARDADAS['j-2'])
    }
    if (ruta.includes('/estadisticas-jugador')) {
      return Promise.resolve({ contenido: [], pagina: 0, tamano: 20, totalElementos: 0, totalPaginas: 0 })
    }
    return respuesta instanceof ApiError ? Promise.reject(respuesta) : Promise.resolve(respuesta)
  })
}

function otorgar(...codigos: string[]) {
  sesion.yo.permisos = codigos.map((codigo) => ({ codigo, modulo: 'M-08', ambito: 'LIGA', clubId: null }))
}

function error(status: number, codigo: string, detail: string) {
  return new ApiError({ title: 'Error', status, detail, codigo })
}

function montar(busqueda = '') {
  const enrutador = createMemoryRouter([{ path: RUTA, element: <PantallaTablaPosiciones /> }], {
    initialEntries: [`${RUTA}${busqueda}`],
  })
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <RouterProvider router={enrutador} />
    </QueryClientProvider>,
  )
  return enrutador
}

function consultasDeTabla(): string[] {
  return get.mock.calls
    .map(([ruta]) => String(ruta))
    .filter((ruta) => /^grupos\/[^/]+\/(tabla$|estadisticas-jugador)/.test(ruta))
}

function consultasDeHistorial(): string[] {
  return get.mock.calls.map(([ruta]) => String(ruta)).filter((ruta) => ruta.endsWith('/tabla/historial'))
}

function consultasDeGuardada(): string[] {
  return get.mock.calls.map(([ruta]) => String(ruta)).filter((ruta) => /^jornadas\/[^/]+\/tabla$/.test(ruta))
}

describe('PantallaTablaPosiciones (F-29, H-18.2)', () => {
  beforeEach(() => {
    get.mockReset()
    post.mockReset()
    otorgar(...CONSULTAR)
    responder()
  })

  it('VAL-015 · DEC-270: sin consultar temporadas no monta la tabla ni la pide', () => {
    otorgar('partidos.partido:CONSULTAR')
    montar()

    expect(screen.getByRole('heading', { name: 'No tienes permiso para esta acción' })).toBeInTheDocument()
    expect(get).not.toHaveBeenCalled()
  })

  it('H-18 criterio 1 · RF-049 · DEC-270: con la temporada activa y su primer grupo, muestra PJ a puntos en el orden del backend', async () => {
    montar()

    const tablaHtml = await screen.findByRole('table')
    expect(consultasDeTabla()).toEqual(['grupos/g-a/tabla'])
    expect(screen.getByRole('heading', { name: 'Libre Primera · Grupo A' })).toBeInTheDocument()
    for (const columna of ['Pos', 'Equipo', 'PJ', 'PG', 'PE', 'PP', 'GF', 'GC', 'DG', 'Pts']) {
      expect(within(tablaHtml).getByRole('columnheader', { name: new RegExp(`^${columna}`) })).toBeInTheDocument()
    }
    const equipos = within(tablaHtml).getAllByRole('rowheader').map((celda) => celda.querySelector('span')?.textContent)
    expect(equipos).toEqual(['Zeta', 'Alfa', 'Beta', 'Delta'])
    expect(screen.getByText('Victoria 3 · Empate 1 · Derrota 0')).toBeInTheDocument()
  })

  it('DEC-72: los parámetros de demostración se rotulan «No oficial» con su versión', async () => {
    montar()

    await screen.findByRole('table')
    expect(screen.getByText('No oficial')).toBeInTheDocument()
    expect(screen.getByText('Parámetros versión 3')).toBeInTheDocument()
  })

  it('H-18 criterio 2 · RF-050 · DEC-270: el criterio que definió el empate se ve en la fila y su tooltip lo explica', async () => {
    responder(
      tabla({
        filas: [
          fila('e-alfa', 'Alfa', { posicion: 1, puntos: 4, definidoPor: 'ENFRENTAMIENTO_DIRECTO' }),
          fila('e-beta', 'Beta', { posicion: 2, puntos: 4, definidoPor: 'ENFRENTAMIENTO_DIRECTO' }),
          fila('e-zeta', 'Zeta', { posicion: 3, puntos: 3 }),
        ],
        empatesPendientes: [],
      }),
    )
    montar()

    const boton = await screen.findByRole('button', { name: 'Alfa: desempate por enfrentamiento directo' })
    const tooltip = document.getElementById(boton.getAttribute('aria-describedby') ?? '')
    expect(tooltip).toHaveAttribute('role', 'tooltip')
    expect(tooltip).not.toBeVisible()

    await userEvent.tab()
    while (document.activeElement !== boton) {
      await userEvent.tab()
    }
    expect(tooltip).toBeVisible()
    expect(tooltip).toHaveTextContent('Resultado de los partidos entre los equipos empatados.')
    await userEvent.keyboard('{Escape}')
    expect(tooltip).not.toBeVisible()
    expect(screen.queryByRole('button', { name: /Zeta: desempate/ })).not.toBeInTheDocument()
  })

  it('H-18 criterio 4 · RF-055: la efectividad va en una columna aparte rotulada «Calculado»; sin partidos, «—»', async () => {
    montar()

    const tablaHtml = await screen.findByRole('table')
    expect(within(tablaHtml).getByRole('columnheader', { name: /Calculado/ })).toHaveTextContent('Efect.')
    const delta = within(tablaHtml).getByRole('row', { name: /Delta/ })
    expect(within(delta).getByLabelText('Sin partidos jugados')).toHaveTextContent('—')
    expect(within(within(tablaHtml).getByRole('row', { name: /Zeta/ })).getByText('50.0 %')).toBeInTheDocument()
  })

  it('DEC-27: el empate pendiente se marca en sus filas; sin partidos.sorteo:REGISTRAR no hay botón', async () => {
    montar()

    await screen.findByRole('table')
    expect(screen.getByText('Un empate sigue después de todos los criterios')).toBeInTheDocument()
    expect(screen.getAllByText('Empate')).toHaveLength(3)
    expect(screen.queryByRole('button', { name: /Registrar sorteo/ })).not.toBeInTheDocument()
  })

  it('H-18 criterio 3 · DEC-271: el Presidente ordena el sorteo, envía todos los equipos con el motivo y la tabla lo aplica', async () => {
    otorgar(...CONSULTAR, SORTEO)
    post.mockResolvedValue(RESUELTA)
    montar()

    await userEvent.click(await screen.findByRole('button', { name: 'Registrar sorteo del 1.º lugar' }))
    const dialogo = screen.getByRole('dialog', { name: 'Registrar sorteo del 1.º lugar' })
    // Beta sube dos lugares: Beta, Zeta, Alfa.
    await userEvent.click(within(dialogo).getByRole('button', { name: 'Subir a Beta' }))
    await userEvent.click(within(dialogo).getByRole('button', { name: 'Subir a Beta' }))
    expect(within(dialogo).getByRole('button', { name: 'Subir a Beta' })).toBeDisabled()

    await userEvent.type(within(dialogo).getByLabelText(/Motivo/), 'corto')
    await userEvent.click(within(dialogo).getByRole('button', { name: 'Registrar sorteo' }))
    expect(within(dialogo).getByRole('alert')).toHaveTextContent('al menos 10 caracteres')
    expect(post).not.toHaveBeenCalled()

    await userEvent.type(within(dialogo).getByLabelText(/Motivo/), ': sorteo con moneda ante los delegados')
    await userEvent.click(within(dialogo).getByRole('button', { name: 'Registrar sorteo' }))

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('grupos/g-a/sorteos', {
        equipos: ['e-beta', 'e-zeta', 'e-alfa'],
        motivo: 'corto: sorteo con moneda ante los delegados',
      }),
    )
    expect(await screen.findByRole('status')).toHaveTextContent('Sorteo registrado. La tabla ya aplica el nuevo orden.')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    const equipos = within(screen.getByRole('table'))
      .getAllByRole('rowheader')
      .map((celda) => celda.querySelector('span')?.textContent)
    expect(equipos).toEqual(['Beta', 'Zeta', 'Alfa', 'Delta'])
    expect(within(screen.getByRole('table')).getAllByText('Sorteo')).toHaveLength(3)
    expect(screen.queryByText('Empate')).not.toBeInTheDocument()
  })

  it('RN-021: un 400 del motivo se muestra en el campo y el modal sigue abierto', async () => {
    otorgar(...CONSULTAR, SORTEO)
    post.mockRejectedValue(error(400, 'RN-021', 'Explica el motivo del sorteo con 10 a 500 caracteres.'))
    montar()

    await userEvent.click(await screen.findByRole('button', { name: 'Registrar sorteo del 1.º lugar' }))
    const dialogo = screen.getByRole('dialog')
    await userEvent.type(within(dialogo).getByLabelText(/Motivo/), 'Sorteo ante delegados')
    await userEvent.click(within(dialogo).getByRole('button', { name: 'Registrar sorteo' }))

    expect(await within(dialogo).findByRole('alert')).toHaveTextContent('Explica el motivo del sorteo con 10 a 500 caracteres.')
    expect(within(dialogo).getByLabelText(/Motivo/)).toHaveAttribute('aria-invalid', 'true')
  })

  it('VAL-011: si el empate ya cambió (409), cierra el modal, explica la causa y vuelve a pedir la tabla', async () => {
    otorgar(...CONSULTAR, SORTEO)
    post.mockRejectedValue(
      error(409, 'VAL-011', 'Esos equipos no forman un empate que siga después de todos los criterios de desempate.'),
    )
    montar()

    await userEvent.click(await screen.findByRole('button', { name: 'Registrar sorteo del 1.º lugar' }))
    await userEvent.type(within(screen.getByRole('dialog')).getByLabelText(/Motivo/), 'Sorteo ante delegados')
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Registrar sorteo' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Esos equipos no forman un empate')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await waitFor(() => expect(consultasDeTabla()).toHaveLength(2))
  })

  it('RF-050: si los criterios vigentes no incluyen el sorteo, lo explica y no ofrece el botón', async () => {
    otorgar(...CONSULTAR, SORTEO)
    const base = tabla()
    responder({ ...base, parametros: { ...base.parametros!, admiteSorteo: false } })
    montar()

    await screen.findByRole('table')
    expect(screen.getByText('Los criterios vigentes no incluyen el sorteo: los equipos comparten el lugar.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Registrar sorteo/ })).not.toBeInTheDocument()
  })

  it('DEC-270: cambiar de grupo actualiza la URL y pide su tabla', async () => {
    const enrutador = montar()

    await screen.findByRole('table')
    await userEvent.selectOptions(screen.getByLabelText('Categoría y grupo'), 'g-b')

    await waitFor(() => expect(consultasDeTabla()).toContain('grupos/g-b/tabla'))
    expect(enrutador.state.location.search).toBe('?temporada=t-activa&grupo=g-b')
  })

  it('VAL-024: un grupo fuera de ámbito (404) muestra el error sin la tabla', async () => {
    responder(error(404, 'NO_ENCONTRADO', 'El recurso no existe o no tienes acceso a él.'))
    montar('?temporada=t-activa&grupo=g-a')

    expect(await screen.findByText(/No encontramos esta información/)).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('B-17.2 · RF-054 · DEC-272: la pestaña Jugadores pide las estadísticas del grupo solo al abrirla', async () => {
    montar()

    await screen.findByRole('table')
    expect(consultasDeTabla()).toEqual(['grupos/g-a/tabla'])

    await userEvent.click(screen.getByRole('tab', { name: 'Jugadores' }))

    await waitFor(() =>
      expect(consultasDeTabla()).toContain('grupos/g-a/estadisticas-jugador?pagina=0'),
    )
    expect(
      await screen.findByText('Este grupo aún no tiene estadísticas de jugadores'),
    ).toBeInTheDocument()
  })

  it('RF-049: sin parámetros en la temporada explica por qué no hay tabla', async () => {
    responder(tabla({ parametros: null, filas: [], empatesPendientes: [] }))
    montar()

    expect(await screen.findByText('La temporada no tiene parámetros')).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('B-16.2 · RF-051: «Histórico por jornada» muestra la foto más reciente, distinguida y sin sorteo', async () => {
    otorgar(...CONSULTAR, SORTEO)
    montar()

    await screen.findByRole('table')
    await userEvent.click(screen.getByRole('tab', { name: 'Histórico por jornada' }))

    expect(await screen.findByRole('heading', { name: 'Jornada 2 · Libre Primera · Grupo A' })).toBeInTheDocument()
    expect(consultasDeHistorial()).toEqual(['grupos/g-a/tabla/historial'])
    expect(consultasDeGuardada()).toEqual(['jornadas/j-2/tabla'])
    expect(screen.getByText('Foto guardada')).toBeInTheDocument()
    expect(screen.getByText('La tabla quedó congelada al cerrar la jornada 2')).toBeInTheDocument()
    expect(screen.getByText(/Si después se corrige un resultado, la foto no cambia/)).toBeInTheDocument()
    expect(screen.getByText('Un empate quedó pendiente al cierre')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Registrar sorteo/ })).not.toBeInTheDocument()
  })

  it('B-16.2: elegir otra jornada carga su foto', async () => {
    montar()

    await screen.findByRole('table')
    await userEvent.click(screen.getByRole('tab', { name: 'Histórico por jornada' }))
    await screen.findByRole('heading', { name: 'Jornada 2 · Libre Primera · Grupo A' })

    await userEvent.selectOptions(screen.getByLabelText('Jornada cerrada'), 'j-1')

    expect(await screen.findByRole('heading', { name: 'Jornada 1 · Libre Primera · Grupo A' })).toBeInTheDocument()
    expect(consultasDeGuardada()).toContain('jornadas/j-1/tabla')
    expect(screen.queryByText('Un empate quedó pendiente al cierre')).not.toBeInTheDocument()
  })

  it('B-16.2: sin fotos guardadas lo explica y permite volver a la tabla actual', async () => {
    responder(tabla(), [])
    montar()

    await screen.findByRole('table')
    await userEvent.click(screen.getByRole('tab', { name: 'Histórico por jornada' }))

    expect(await screen.findByText('Este grupo todavía no tiene tablas guardadas')).toBeInTheDocument()
    expect(consultasDeGuardada()).toEqual([])

    await userEvent.click(screen.getByRole('button', { name: 'Ver tabla actual' }))

    expect(await screen.findByRole('table')).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Equipos' })).toHaveAttribute('aria-selected', 'true')
  })

  it('RF-051: si la foto no está disponible, explica el 409 y no muestra la tabla', async () => {
    responder(
      tabla(),
      FOTOS,
      error(409, 'RF-051', 'La jornada 2 todavía no ha cerrado: la tabla se guarda al finalizar sus partidos.'),
    )
    montar()

    await screen.findByRole('table')
    await userEvent.click(screen.getByRole('tab', { name: 'Histórico por jornada' }))

    expect(
      await screen.findByText('La jornada 2 todavía no ha cerrado: la tabla se guarda al finalizar sus partidos.'),
    ).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })
})

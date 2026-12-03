import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PantallaLiguilla } from '@/features/competencias/liguilla/PantallaLiguilla'
import type { EquipoLlave, Liguilla, Llave, PartidoLlave } from '@/features/competencias/liguilla/tipos'
import type { Jornada } from '@/features/programacion/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get, post, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-programador', nombreMostrado: 'Programador', correo: null },
      asignaciones: [],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get, post } }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({ useSesionActual: () => sesion }))

const CONSULTAR = ['partidos.partido:CONSULTAR', 'temporadas.temporada:CONSULTAR']
const GENERAR = 'competencias.fase:EDITAR'
const EDITAR_JORNADA = 'programacion.jornada:EDITAR'
const EDITAR_PARAMETROS = 'temporadas.parametros:EDITAR'
const RUTA = '/app/partidos/liguilla'

function pagina<T>(contenido: T[]) {
  return { contenido, pagina: 0, tamano: 100, totalElementos: contenido.length, totalPaginas: 1 }
}

const TEMPORADAS = pagina([
  { id: 't-cerrada', nombre: 'Temporada 2030', estado: 'CERRADA' },
  { id: 't-activa', nombre: 'Temporada 2031', estado: 'ACTIVA' },
])

const CATEGORIAS = [
  {
    id: 'ct1',
    categoria: { id: 'c1', nombre: 'Libre Primera', tipo: 'LIBRE', orden: 1 },
    diasJuego: [6],
    grupos: [
      { id: 'g-a', nombre: 'A', equipos: 8 },
      { id: 'g-b', nombre: 'B', equipos: 8 },
    ],
  },
]

const CANCHAS = pagina([
  { id: 'ca-1', nombre: 'Cancha 1', ubicacion: 'UNIDAD_DEPORTIVA', activa: true },
])

const NOMBRES = ['Alfa', 'Beta', 'Gamma', 'Delta', 'Epsilon', 'Zeta', 'Eta', 'Theta']

function equipo(siembra: number): EquipoLlave {
  return { id: `e-${siembra}`, nombre: NOMBRES[siembra - 1], siembra }
}

const CLASIFICADOS = NOMBRES.map((nombre, indice) => ({
  siembra: indice + 1,
  posicionTabla: indice + 1,
  equipo: { id: `e-${indice + 1}`, nombre },
  puntos: 40 - indice * 3,
}))

function partido(cambios: Partial<PartidoLlave> = {}): PartidoLlave {
  return {
    id: 'p-1',
    jornadaId: 'jf-1',
    jornadaNumero: 1,
    inicio: '2031-12-06T10:00:00-06:00',
    cancha: { id: 'ca-1', nombre: 'Cancha 1' },
    estado: 'PROGRAMADO',
    golesLocal: null,
    golesVisitante: null,
    penalesLocal: null,
    penalesVisitante: null,
    oficial: false,
    ...cambios,
  }
}

function llave(ronda: number, orden: number, cambios: Partial<Llave> = {}): Llave {
  return {
    id: `l-${ronda}-${orden}`,
    ronda,
    orden,
    equipoA: null,
    equipoB: null,
    ganador: null,
    siguienteLlaveId: ronda < 3 ? `l-${ronda + 1}-${Math.ceil(orden / 2)}` : null,
    partido: null,
    programable: false,
    ...cambios,
  }
}

const PARAMETROS = { version: 3, esDemo: true, clasificados: 8, formato: 'PARTIDO_UNICO' as const, empatePorPenales: true }

function liguilla(cambios: Partial<Liguilla> = {}): Liguilla {
  return {
    grupo: { id: 'g-a', nombre: 'A' },
    temporada: { id: 't-activa', nombre: 'Temporada 2031', estado: 'ACTIVA' },
    categoria: { id: 'c1', nombre: 'Libre Primera' },
    parametros: PARAMETROS,
    fase: null,
    clasificados: [],
    rondas: 3,
    llaves: [],
    bloqueos: [],
    ...cambios,
  }
}

const VISTA_PREVIA = liguilla({
  clasificados: CLASIFICADOS,
  llaves: [
    [1, 8],
    [4, 5],
    [2, 7],
    [3, 6],
  ].map(([a, b], indice) =>
    llave(1, indice + 1, { id: null, siguienteLlaveId: null, equipoA: equipo(a), equipoB: equipo(b) }),
  ),
})

const CON_BLOQUEOS = liguilla({
  bloqueos: [
    { codigo: 'RF-077', mensaje: 'La fase regular no ha terminado: faltan 3 partidos con resultado oficial.' },
    { codigo: 'VAL-011', mensaje: 'Hay un empate en el 8.º lugar: regístralo con el sorteo de la tabla.' },
  ],
})

const FASE = {
  id: 'f-1',
  estado: 'EN_JUEGO' as const,
  parametrosVersion: 3,
  configuradaPor: { id: 'perfil-programador', nombre: 'Programador de la liga' },
  creadaEn: '2031-11-30T10:00:00-06:00',
  campeon: null,
  subcampeon: null,
}

/** Cuartos: 1-1 empatada y definida en penales, 1-2 sin resultado, 1-3 programable y 1-4 terminada. */
const EN_JUEGO = liguilla({
  fase: FASE,
  clasificados: CLASIFICADOS,
  llaves: [
    llave(1, 1, {
      equipoA: equipo(1),
      equipoB: equipo(8),
      ganador: { id: 'e-1', nombre: 'Alfa' },
      partido: partido({
        id: 'p-11',
        estado: 'FINALIZADO',
        golesLocal: 1,
        golesVisitante: 1,
        penalesLocal: 4,
        penalesVisitante: 3,
        oficial: true,
      }),
    }),
    llave(1, 2, { equipoA: equipo(4), equipoB: equipo(5), partido: partido({ id: 'p-12' }) }),
    llave(1, 3, { equipoA: equipo(2), equipoB: equipo(7), programable: true }),
    llave(1, 4, {
      equipoA: equipo(3),
      equipoB: equipo(6),
      ganador: { id: 'e-3', nombre: 'Gamma' },
      partido: partido({ id: 'p-14', estado: 'FINALIZADO', golesLocal: 2, golesVisitante: 0, oficial: true }),
    }),
    llave(2, 1, { equipoA: equipo(1) }),
    llave(2, 2, { equipoA: equipo(3) }),
    llave(3, 1),
  ],
})

const CONCLUIDA = liguilla({
  ...EN_JUEGO,
  fase: {
    ...FASE,
    estado: 'CONCLUIDA',
    campeon: { id: 'e-1', nombre: 'Alfa' },
    subcampeon: { id: 'e-3', nombre: 'Gamma' },
  },
})

function jornada(id: string, numero: number, cambios: Partial<Jornada> = {}): Jornada {
  return {
    id,
    grupoId: 'g-a',
    numero,
    estadoPublicacion: 'BORRADOR',
    creadoEn: '2031-11-30T10:00:00-06:00',
    actualizadoEn: '2031-11-30T10:00:00-06:00',
    ...cambios,
  }
}

/** Una regular con número alto para comprobar que la nueva de la fase no la cuenta. */
const REGULAR = jornada('jr-15', 15, { estadoPublicacion: 'PUBLICADO' })

type Respuestas = {
  respuesta?: Liguilla | ApiError
  jornadas?: Jornada[]
}

function responder({ respuesta = VISTA_PREVIA, jornadas = [REGULAR] }: Respuestas = {}) {
  get.mockImplementation((ruta: string) => {
    if (ruta.startsWith('temporadas?')) {
      return Promise.resolve(TEMPORADAS)
    }
    if (ruta.includes('/categorias')) {
      return Promise.resolve(CATEGORIAS)
    }
    if (ruta.startsWith('jornadas?')) {
      return Promise.resolve(pagina(jornadas))
    }
    if (ruta.startsWith('canchas?')) {
      return Promise.resolve(CANCHAS)
    }
    if (ruta.endsWith('/liguilla')) {
      return respuesta instanceof ApiError ? Promise.reject(respuesta) : Promise.resolve(respuesta)
    }
    return Promise.reject(new Error(`GET no simulado: ${ruta}`))
  })
}

function otorgar(...codigos: string[]) {
  sesion.yo.permisos = codigos.map((codigo) => ({ codigo, modulo: 'M-10', ambito: 'LIGA', clubId: null }))
}

function error(status: number, codigo: string, detail: string) {
  return new ApiError({ title: 'Error', status, detail, codigo })
}

function montar(busqueda = '') {
  const enrutador = createMemoryRouter([{ path: RUTA, element: <PantallaLiguilla /> }], {
    initialEntries: [`${RUTA}${busqueda}`],
  })
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })}
    >
      <RouterProvider router={enrutador} />
    </QueryClientProvider>,
  )
  return enrutador
}

function posts(ruta: string) {
  return post.mock.calls.filter(([destino]) => destino === ruta)
}

beforeEach(() => {
  get.mockReset()
  post.mockReset()
  sesion.yo.permisos = []
})

describe('PantallaLiguilla (B-05, UI-019, B-25.3)', () => {
  it('DEC-303: sin los dos permisos de consulta muestra la página sin permiso y no consulta', () => {
    otorgar('partidos.partido:CONSULTAR')
    responder()
    montar()

    expect(screen.getByRole('heading', { name: 'No tienes permiso para esta acción' })).toBeInTheDocument()
    expect(get).not.toHaveBeenCalled()
  })

  it('DEC-303: por omisión consulta la liguilla del primer grupo de la temporada activa', async () => {
    otorgar(...CONSULTAR)
    responder()
    montar()

    expect(await screen.findByRole('heading', { name: 'Libre Primera · Grupo A' })).toBeInTheDocument()
    expect(get).toHaveBeenCalledWith('grupos/g-a/liguilla')
    expect(screen.getByLabelText('Temporada')).toHaveValue('t-activa')
    expect(screen.getByText('Sin generar')).toBeInTheDocument()
  })

  it('DEC-304: con bloqueos lista sus mensajes sin códigos y deshabilita «Generar liguilla»', async () => {
    otorgar(...CONSULTAR, GENERAR)
    responder({ respuesta: CON_BLOQUEOS })
    montar()

    const alerta = await screen.findByRole('alert')
    expect(within(alerta).getByText(/faltan 3 partidos con resultado oficial/)).toBeInTheDocument()
    expect(within(alerta).getByText(/empate en el 8.º lugar/)).toBeInTheDocument()
    expect(screen.queryByText(/RF-077|VAL-011/)).not.toBeInTheDocument()

    const generar = screen.getByRole('button', { name: 'Generar liguilla' })
    expect(generar).toBeDisabled()
    expect(generar).toHaveAccessibleDescription(/Se habilita cuando no quede ninguna condición pendiente/)
    expect(screen.getByText(/Aparece cuando la tabla tenga al menos 8 equipos/)).toBeInTheDocument()
  })

  it('DEC-304: muestra la vista previa con los clasificados y los cruces de cuartos', async () => {
    otorgar(...CONSULTAR)
    responder()
    montar()

    expect(
      await screen.findByRole('heading', { name: 'Vista previa: así quedaría con la tabla actual' }),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Cuartos de final' })).toBeInTheDocument()
    expect(screen.getAllByRole('row')).toHaveLength(9)
    expect(screen.getAllByText('Theta').length).toBeGreaterThan(0)
  })

  it('DEC-291: sin el permiso no hay botón para generar', async () => {
    otorgar(...CONSULTAR)
    responder()
    montar()

    await screen.findByRole('heading', { name: 'Libre Primera · Grupo A' })
    expect(screen.queryByRole('button', { name: 'Generar liguilla' })).not.toBeInTheDocument()
  })

  it('DEC-291, D-12: cancelar la confirmación no genera', async () => {
    const usuario = userEvent.setup()
    otorgar(...CONSULTAR, GENERAR)
    responder()
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Generar liguilla' }))
    const dialogo = screen.getByRole('dialog', { name: /Generar la liguilla de Libre Primera · Grupo A/ })
    expect(within(dialogo).getByText(/Clasifican los 8 primeros de la tabla actual/)).toBeInTheDocument()
    expect(within(dialogo).getByText(/No se puede deshacer ni volver a generar/)).toBeInTheDocument()

    await usuario.click(within(dialogo).getByRole('button', { name: 'Cancelar' }))

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(post).not.toHaveBeenCalled()
  })

  it('DEC-291: al confirmar manda el POST sin cuerpo y muestra el cuadro', async () => {
    const usuario = userEvent.setup()
    otorgar(...CONSULTAR, GENERAR)
    responder()
    post.mockImplementation(() => {
      responder({ respuesta: EN_JUEGO })
      return Promise.resolve(EN_JUEGO)
    })
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Generar liguilla' }))
    await usuario.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Generar liguilla' }))

    expect(post).toHaveBeenCalledTimes(1)
    expect(post).toHaveBeenCalledWith('grupos/g-a/liguilla')
    expect(await screen.findByRole('status')).toHaveTextContent(/Liguilla generada: clasificaron 8 equipos/)
    expect(screen.getByRole('heading', { name: 'Final' })).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Generar liguilla' })).not.toBeInTheDocument()
  })

  it('VAL-011: un empate en el corte al generar enlaza al sorteo de la tabla del grupo', async () => {
    const usuario = userEvent.setup()
    otorgar(...CONSULTAR, GENERAR)
    responder()
    post.mockRejectedValue(error(409, 'VAL-011', 'Dos equipos comparten el 8.º lugar.'))
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Generar liguilla' }))
    await usuario.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Generar liguilla' }))

    const alerta = await screen.findByRole('alert')
    expect(alerta).toHaveTextContent('Dos equipos comparten el 8.º lugar.')
    expect(within(alerta).getByRole('link', { name: /Registra el sorteo/ })).toHaveAttribute(
      'href',
      '/app/partidos/tabla?temporada=t-activa&grupo=g-a',
    )
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('DEC-305: nombra las rondas y muestra penales, ganador, partidos sin resultado y llaves por definir', async () => {
    otorgar(...CONSULTAR)
    responder({ respuesta: EN_JUEGO })
    montar()

    expect(await screen.findByRole('heading', { name: 'Cuartos de final' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Semifinal' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Final' })).toBeInTheDocument()
    expect(screen.getByText('En juego')).toBeInTheDocument()

    const empatada = screen.getByRole('article', { name: 'Llave 1-1' })
    expect(empatada).toHaveTextContent('(penales 4)')
    expect(empatada).toHaveTextContent('(penales 3)')
    expect(within(empatada).getByText('Oficial')).toBeInTheDocument()
    expect(within(empatada).getByText('Ganador')).toBeInTheDocument()
    expect(within(empatada).getByText('Alfa')).toHaveClass('font-semibold')
    expect(within(empatada).getByRole('link', { name: 'Ver partido Alfa vs. Theta' })).toHaveAttribute(
      'href',
      '/app/partidos/p-11',
    )

    const sinResultado = screen.getByRole('article', { name: 'Llave 1-2' })
    expect(within(sinResultado).getByText('Sin resultado oficial')).toBeInTheDocument()
    expect(within(sinResultado).getByText('Programado')).toBeInTheDocument()
    expect(within(sinResultado).queryByText('Ganador')).not.toBeInTheDocument()

    const semifinal = screen.getByRole('article', { name: 'Llave 2-1' })
    expect(within(semifinal).getByText('Por definir')).toBeInTheDocument()
    expect(within(semifinal).getByText('Ganador de la llave 1-2')).toBeInTheDocument()

    const final = screen.getByRole('article', { name: 'Llave 3-1' })
    expect(within(final).getAllByText('Por definir')).toHaveLength(2)

    // Sin el permiso de programar, la llave programable solo lo avisa (DEC-306).
    const programable = screen.getByRole('article', { name: 'Llave 1-3' })
    expect(within(programable).getByText('Pendiente de programar')).toBeInTheDocument()
    expect(within(programable).queryByRole('button')).not.toBeInTheDocument()
  })

  it('RF-081: con la fase concluida destaca al campeón y al subcampeón', async () => {
    otorgar(...CONSULTAR)
    responder({ respuesta: CONCLUIDA })
    montar()

    const campeon = await screen.findByRole('region', { name: 'Campeón de la liguilla' })
    expect(within(campeon).getByText('Campeón').nextElementSibling).toHaveTextContent('Alfa')
    expect(within(campeon).getByText('Subcampeón').nextElementSibling).toHaveTextContent('Gamma')
    expect(screen.getByText('Concluida')).toBeInTheDocument()
  })

  it('DEC-308: rotula «No oficial» los parámetros de demostración y enlaza a F-11 con su permiso', async () => {
    otorgar(...CONSULTAR, EDITAR_PARAMETROS)
    responder()
    montar()

    const parametros = await screen.findByRole('region', { name: 'Parámetros de la liguilla' })
    expect(within(parametros).getByText('No oficial')).toBeInTheDocument()
    expect(within(parametros).getByText('Partido único')).toBeInTheDocument()
    expect(within(parametros).getByText('Penales')).toBeInTheDocument()
    expect(within(parametros).getByRole('link', { name: 'Editar parámetros en F-11' })).toHaveAttribute(
      'href',
      '/app/administracion/temporadas/t-activa/estructura?pestana=parametros',
    )
  })

  it('DEC-308: sin el permiso de parámetros no muestra el enlace a F-11; sin parámetros lo explica', async () => {
    otorgar(...CONSULTAR)
    responder({ respuesta: liguilla({ parametros: null, rondas: 0 }) })
    montar()

    expect(await screen.findByText('La temporada no tiene parámetros')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Editar parámetros en F-11' })).not.toBeInTheDocument()
  })

  describe('Programar el partido de una llave (DEC-306)', () => {
    async function abrirModal(jornadas: Jornada[]) {
      const usuario = userEvent.setup()
      otorgar(...CONSULTAR, EDITAR_JORNADA)
      responder({ respuesta: EN_JUEGO, jornadas })
      montar()

      await usuario.click(await screen.findByRole('button', { name: 'Programar partido Beta vs. Eta' }))
      const dialogo = screen.getByRole('dialog', { name: 'Programar partido de la llave' })
      return { usuario, dialogo }
    }

    function capturar(dialogo: HTMLElement) {
      fireEvent.change(within(dialogo).getByLabelText(/Cancha/), { target: { value: 'ca-1' } })
      fireEvent.change(within(dialogo).getByLabelText(/Inicio/), { target: { value: '2031-12-13T10:00' } })
    }

    it('fija los equipos de la llave y registra el partido en la jornada de la fase en borrador', async () => {
      const { usuario, dialogo } = await abrirModal([REGULAR, jornada('jf-1', 1, { faseId: 'f-1' })])
      post.mockResolvedValue({ id: 'p-13' })

      expect(within(dialogo).getByText(/Beta/)).toBeInTheDocument()
      expect(within(dialogo).getByText(/Eta/)).toBeInTheDocument()
      expect(within(dialogo).queryByLabelText(/Equipo local/)).not.toBeInTheDocument()
      expect(within(dialogo).getByText('Cuartos de final', { exact: false })).toBeInTheDocument()
      const selector = within(dialogo).getByLabelText(/Jornada/)
      await waitFor(() => expect(selector).toHaveValue('jf-1'))
      expect(within(selector).getByRole('option', { name: 'Jornada 1 de la liguilla' })).toBeInTheDocument()
      expect(within(selector).getByRole('option', { name: 'Nueva: Jornada 2 de la liguilla' })).toBeInTheDocument()

      capturar(dialogo)
      await usuario.click(within(dialogo).getByRole('button', { name: 'Programar partido' }))

      await waitFor(() => expect(post).toHaveBeenCalledTimes(1))
      expect(post).toHaveBeenCalledWith('jornadas/jf-1/partidos', {
        equipoLocalId: 'e-2',
        equipoVisitanteId: 'e-7',
        canchaId: 'ca-1',
        inicio: '2031-12-13T10:00:00-06:00',
        llaveId: 'l-1-3',
      })
      const aviso = await screen.findByRole('status')
      expect(aviso).toHaveTextContent('Partido programado en la Jornada 1 de la liguilla.')
      expect(within(aviso).getByRole('link', { name: 'Programación' })).toHaveAttribute(
        'href',
        '/app/programacion/jornadas',
      )
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    })

    it('con «Nueva» crea la jornada de la fase con el siguiente número y luego el partido', async () => {
      const { usuario, dialogo } = await abrirModal([
        REGULAR,
        jornada('jf-1', 1, { faseId: 'f-1', estadoPublicacion: 'PUBLICADO' }),
      ])
      post.mockImplementation((ruta: string) =>
        Promise.resolve(ruta === 'jornadas' ? jornada('jf-2', 2, { faseId: 'f-1' }) : { id: 'p-13' }),
      )

      const selector = within(dialogo).getByLabelText(/Jornada/)
      await waitFor(() => expect(selector).toHaveValue('nueva'))
      expect(within(selector).getByRole('option', { name: 'Nueva: Jornada 2 de la liguilla' })).toBeInTheDocument()
      expect(within(dialogo).getByText(/ya no admite partidos/)).toBeInTheDocument()

      capturar(dialogo)
      await usuario.click(within(dialogo).getByRole('button', { name: 'Programar partido' }))

      await waitFor(() => expect(post).toHaveBeenCalledTimes(2))
      expect(post.mock.calls[0]).toEqual(['jornadas', { grupoId: 'g-a', faseId: 'f-1', numero: 2 }])
      expect(post.mock.calls[1][0]).toBe('jornadas/jf-2/partidos')
      expect(post.mock.calls[1][1]).toMatchObject({ equipoLocalId: 'e-2', equipoVisitanteId: 'e-7', llaveId: 'l-1-3' })
      expect(await screen.findByRole('status')).toHaveTextContent('Jornada 2 de la liguilla')
    })

    it('si el partido falla después de crear la jornada, reintentar no crea otra', async () => {
      const { usuario, dialogo } = await abrirModal([REGULAR])
      let intentos = 0
      post.mockImplementation((ruta: string) => {
        if (ruta === 'jornadas') {
          return Promise.resolve(jornada('jf-1', 1, { faseId: 'f-1' }))
        }
        intentos += 1
        return intentos === 1
          ? Promise.reject(error(409, 'VAL-004', 'La cancha está ocupada a esa hora por otro partido.'))
          : Promise.resolve({ id: 'p-13' })
      })

      await waitFor(() => expect(within(dialogo).getByLabelText(/Jornada/)).toHaveValue('nueva'))
      capturar(dialogo)
      await usuario.click(within(dialogo).getByRole('button', { name: 'Programar partido' }))

      expect(await within(dialogo).findByText('La cancha está ocupada a esa hora por otro partido.')).toBeInTheDocument()
      expect(within(dialogo).getByLabelText(/Jornada/)).toHaveValue('jf-1')
      expect(within(dialogo).getByText(/ya se creó; el partido se registrará en ella/)).toBeInTheDocument()

      await usuario.click(within(dialogo).getByRole('button', { name: 'Programar partido' }))

      await waitFor(() => expect(posts('jornadas/jf-1/partidos')).toHaveLength(2))
      expect(posts('jornadas')).toHaveLength(1)
      expect(await screen.findByRole('status')).toHaveTextContent('Jornada 1 de la liguilla')
    })

    it('RF-080: muestra el detalle del 422 sin cerrar el modal', async () => {
      const { usuario, dialogo } = await abrirModal([jornada('jf-1', 1, { faseId: 'f-1' })])
      post.mockRejectedValue(error(422, 'RF-080', 'El local debe ser el equipo mejor sembrado de la llave.'))

      await waitFor(() => expect(within(dialogo).getByLabelText(/Jornada/)).toHaveValue('jf-1'))
      capturar(dialogo)
      await usuario.click(within(dialogo).getByRole('button', { name: 'Programar partido' }))

      expect(await within(dialogo).findByRole('alert')).toHaveTextContent(
        'El local debe ser el equipo mejor sembrado de la llave.',
      )
      expect(screen.getByRole('dialog')).toBeInTheDocument()
    })

    it('valida cancha e inicio antes de enviar', async () => {
      const { usuario, dialogo } = await abrirModal([jornada('jf-1', 1, { faseId: 'f-1' })])

      await waitFor(() => expect(within(dialogo).getByLabelText(/Jornada/)).toHaveValue('jf-1'))
      await usuario.click(within(dialogo).getByRole('button', { name: 'Programar partido' }))

      expect(within(dialogo).getByText('Elige la cancha.')).toBeInTheDocument()
      expect(within(dialogo).getByLabelText(/Inicio/)).toHaveAccessibleDescription(/Indica la fecha y la hora de inicio/)
      expect(post).not.toHaveBeenCalled()
    })
  })
})

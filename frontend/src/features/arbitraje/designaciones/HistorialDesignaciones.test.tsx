import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  PantallaDesignaciones,
  RUTA_DESIGNACIONES,
} from '@/features/arbitraje/designaciones/PantallaDesignaciones'
import type {
  DesignacionesJornada,
  HistorialDesignacion,
  PartidoDesignable,
} from '@/features/arbitraje/designaciones/tipos'
import type { Arbitro } from '@/features/arbitraje/tipos'
import type { Ambito, Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'
import type { Pagina } from '@/lib/api/tipos'

const { get, post, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-1', nombreMostrado: 'Comisión', correo: null },
      asignaciones: [],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get, post } }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({
  useSesionActual: () => sesion,
}))

const CONSULTAR = 'arbitraje.designacion:CONSULTAR'
const EDITAR = 'arbitraje.designacion:EDITAR'

function otorgar(ambito: Ambito, ...codigos: string[]) {
  sesion.yo.permisos = codigos.map((codigo) => ({
    codigo,
    modulo: 'M-05',
    ambito,
    clubId: null,
  }))
}

const ref = (id: string, nombre: string) => ({ id, nombre })
const CLUB_NORTE = ref('cl-n', 'Club Norte')
const CLUB_SUR = ref('cl-s', 'Club Sur')

function arbitro(id: string, nombreCompleto: string, club = CLUB_NORTE): Arbitro {
  return {
    id,
    persona: { id: `p-${id}`, nombreCompleto },
    club,
    estado: 'VALIDADO',
    propuestoPor: { id: 'perfil-2' },
    propuestoEn: '2026-08-02T10:00:00-06:00',
  }
}

const ARBITROS: Arbitro[] = [
  arbitro('a-luis', 'Luis Soto', CLUB_SUR),
  arbitro('a-oculto', ''),
  arbitro('a-ana', 'Ana Ruiz'),
  arbitro('a-ana-2', 'Ana Ruiz', ref('cl-a', 'Club Alameda')),
]

function historial(
  id: string,
  cambios: Partial<HistorialDesignacion> = {},
): HistorialDesignacion {
  return {
    id,
    funcion: 'CENTRAL',
    vigente: true,
    automatica: false,
    designadoEn: '2026-11-28T09:40:00-06:00',
    motivoCambio: null,
    arbitro: { id: 'a-ana', nombre: 'Ana Ruiz', club: CLUB_NORTE },
    partido: {
      id: 'p2',
      inicio: '2026-11-29T10:00:00-06:00',
      estado: 'PROGRAMADO',
      cancha: ref('k1', 'Cancha 1'),
      equipoLocal: ref('e1', 'Pumas'),
      equipoVisitante: ref('e2', 'Lobos'),
      categoria: ref('c1', 'Libre'),
      grupo: ref('g1', 'Grupo A'),
      jornada: { id: 'j1', numero: 3, estadoPublicacion: 'PUBLICADO' },
    },
    ...cambios,
  }
}

const VIGENTE = historial('h1', { automatica: true })
const RETIRADA = historial('h2', {
  vigente: false,
  funcion: 'ASISTENTE',
  designadoEn: '2026-11-20T18:05:00-06:00',
  motivoCambio: 'Se lesionó en el entrenamiento',
  partido: {
    ...VIGENTE.partido,
    id: 'p9',
    estado: 'CANCELADO',
    equipoLocal: ref('e3', 'Águilas'),
    equipoVisitante: ref('e4', 'Toros'),
    jornada: { id: 'j2', numero: 4, estadoPublicacion: 'BORRADOR' },
  },
})

function pagina<T>(contenido: T[], numero = 0, totalElementos = contenido.length): Pagina<T> {
  return {
    contenido,
    pagina: numero,
    tamano: 20,
    totalElementos,
    totalPaginas: Math.ceil(totalElementos / 20),
  }
}

function error(status: number, detail = 'Error.') {
  return new ApiError({ title: 'Error', status, detail, codigo: status === 404 ? 'NO_ENCONTRADO' : 'ERROR' })
}

type Responder = (url: string) => unknown

/** Simula el API; `historialDe` responde a `arbitros/{id}/designaciones` y `partidos/{id}/designaciones`. */
function responder(historialDe: Responder, jornada?: DesignacionesJornada) {
  get.mockImplementation(async (url: string) => {
    if (url.startsWith('arbitros?')) {
      return pagina(ARBITROS)
    }
    if (url.includes('/designaciones?')) {
      return historialDe(url)
    }
    if (url.startsWith('designaciones?') && jornada) {
      return jornada
    }
    if (url.startsWith('partidos?')) {
      return pagina([])
    }
    throw new Error(`URL inesperada: ${url}`)
  })
}

function montar(entrada: string) {
  const cliente = new QueryClient({
    defaultOptions: { queries: { retry: false, retryDelay: 0 } },
  })
  const enrutador = createMemoryRouter(
    [{ path: RUTA_DESIGNACIONES, element: <PantallaDesignaciones /> }],
    { initialEntries: [entrada] },
  )

  render(
    <QueryClientProvider client={cliente}>
      <RouterProvider router={enrutador} />
    </QueryClientProvider>,
  )

  return { enrutador, parametros: () => new URLSearchParams(enrutador.state.location.search) }
}

const llamadasA = (prefijo: string) =>
  get.mock.calls.map(([url]) => String(url)).filter((url) => url.startsWith(prefijo))

const HISTORIAL = `${RUTA_DESIGNACIONES}?vista=historial`

describe('Historial por árbitro en F-24 (B-10.2)', () => {
  beforeEach(() => {
    get.mockReset()
    post.mockReset()
    otorgar('LIGA', CONSULTAR, EDITAR)
  })

  it('B-10.2 · DEC-263 · DEC-265: ?vista=historial selecciona la pestaña y lista los árbitros validados por nombre y club', async () => {
    responder(() => pagina([]))
    montar(HISTORIAL)

    expect(screen.getByRole('tab', { name: 'Historial por árbitro' })).toHaveAttribute(
      'aria-selected',
      'true',
    )
    expect(screen.getByRole('tab', { name: 'Jornadas' })).toHaveAttribute('aria-selected', 'false')
    expect(screen.getByText('Elige un árbitro para ver su historial')).toBeInTheDocument()

    const selector = screen.getByRole('combobox', { name: 'Árbitro' })
    await waitFor(() => expect(selector).toBeEnabled())
    expect(within(selector).getAllByRole('option').map((opcion) => opcion.textContent)).toEqual([
      'Elige un árbitro',
      'Ana Ruiz · Club Alameda',
      'Ana Ruiz · Club Norte',
      'Luis Soto · Club Sur',
      'Nombre reservado · Club Norte',
    ])
    expect(llamadasA('arbitros?')).toEqual(['arbitros?estado=VALIDADO&pagina=0&tamano=100'])
    expect(llamadasA('arbitros/')).toHaveLength(0)
  })

  it('B-10.2 · DEC-263: un ?vista desconocido muestra «Jornadas» y la vista por semana', async () => {
    responder(() => pagina([]))
    montar(`${RUTA_DESIGNACIONES}?vista=otra&semana=2026-11-23`)

    expect(screen.getByRole('tab', { name: 'Jornadas' })).toHaveAttribute('aria-selected', 'true')
    expect(await screen.findByText('No hay partidos programados esa semana.')).toBeInTheDocument()
    expect(llamadasA('arbitros?')).toHaveLength(0)
  })

  it('B-10.2 · DEC-263: las pestañas viven en la URL y «Jornadas» quita vista y arbitroId', async () => {
    const usuario = userEvent.setup()
    responder(() => pagina([VIGENTE]))
    const { parametros } = montar(`${HISTORIAL}&arbitroId=a-ana`)
    await screen.findByRole('list', { name: 'Designaciones del árbitro' })

    await usuario.click(screen.getByRole('tab', { name: 'Jornadas' }))
    expect(parametros().toString()).toBe('')
    expect(screen.getByRole('tab', { name: 'Jornadas' })).toHaveAttribute('aria-selected', 'true')

    await usuario.keyboard('{ArrowRight}')
    expect(parametros().toString()).toBe('vista=historial')
    expect(screen.getByRole('tab', { name: 'Historial por árbitro' })).toHaveFocus()
  })

  it('B-10.2 · DEC-263: Inicio y Fin llevan a la primera y a la última pestaña', async () => {
    const usuario = userEvent.setup()
    responder(() => pagina([]))
    const { parametros } = montar(HISTORIAL)
    const historialPestana = screen.getByRole('tab', { name: 'Historial por árbitro' })
    historialPestana.focus()

    await usuario.keyboard('{Home}')
    expect(parametros().get('vista')).toBeNull()
    expect(screen.getByRole('tab', { name: 'Jornadas' })).toHaveFocus()
    expect(screen.getByRole('tab', { name: 'Jornadas' })).toHaveAttribute('aria-selected', 'true')

    await usuario.keyboard('{End}')
    expect(parametros().get('vista')).toBe('historial')
    expect(screen.getByRole('tab', { name: 'Historial por árbitro' })).toHaveFocus()
    expect(screen.getByRole('tab', { name: 'Historial por árbitro' })).toHaveAttribute(
      'aria-selected',
      'true',
    )
  })

  it('B-10.2 · DEC-263: ir al historial y volver a «Jornadas» muestra otra vez la jornada abierta', async () => {
    const usuario = userEvent.setup()
    responder(() => pagina([]), JORNADA)
    const { parametros } = montar(`${RUTA_DESIGNACIONES}?jornadaId=j1`)
    await screen.findByRole('heading', { name: 'Jornada 3' })

    await usuario.click(screen.getByRole('tab', { name: 'Historial por árbitro' }))
    expect(parametros().get('vista')).toBe('historial')
    expect(parametros().get('jornadaId')).toBe('j1')
    expect(screen.queryByRole('heading', { name: 'Jornada 3' })).not.toBeInTheDocument()

    await usuario.click(screen.getByRole('tab', { name: 'Jornadas' }))
    expect(parametros().toString()).toBe('jornadaId=j1')
    expect(await screen.findByRole('heading', { name: 'Jornada 3' })).toBeInTheDocument()
  })

  it('B-10.2 · RF-024: elegir un árbitro pone ?arbitroId y pide su historial desde la página 0', async () => {
    const usuario = userEvent.setup()
    responder(() => pagina([VIGENTE]))
    const { parametros } = montar(HISTORIAL)
    const selector = screen.getByRole('combobox', { name: 'Árbitro' })
    await waitFor(() => expect(selector).toBeEnabled())

    await usuario.selectOptions(selector, 'Ana Ruiz · Club Norte')

    expect(parametros().get('arbitroId')).toBe('a-ana')
    expect(parametros().get('vista')).toBe('historial')
    await screen.findByRole('list', { name: 'Designaciones del árbitro' })
    expect(llamadasA('arbitros/')).toEqual(['arbitros/a-ana/designaciones?pagina=0&tamano=20'])
  })

  it('B-10.2 · DEC-264 · DEC-182: muestra vigente, sin vigencia con su motivo, «Automática» y «Jornada sin publicar»', async () => {
    responder(() => pagina([VIGENTE, RETIRADA]))
    montar(`${HISTORIAL}&arbitroId=a-ana`)

    const lista = await screen.findByRole('list', { name: 'Designaciones del árbitro' })
    const [primera, segunda] = within(lista).getAllByRole('listitem')

    expect(primera).toHaveTextContent('Pumas vs Lobos')
    expect(primera).toHaveTextContent('Central')
    expect(primera).toHaveTextContent('Vigente')
    expect(primera).toHaveTextContent('Automática')
    expect(primera).toHaveTextContent('Libre · Grupo A · Jornada 3')
    expect(primera).toHaveTextContent('Cancha 1')
    expect(primera).toHaveTextContent('Dom 29 nov 2026, 10:00')
    expect(primera).toHaveTextContent('Designado el Sáb 28 nov 2026, 09:40')
    expect(within(primera).getByText('Sáb 28 nov 2026, 09:40')).toHaveAttribute(
      'datetime',
      '2026-11-28T09:40:00-06:00',
    )
    expect(primera).not.toHaveTextContent('Jornada sin publicar')
    expect(primera).not.toHaveTextContent('Motivo')

    expect(segunda).toHaveTextContent('Águilas vs Toros')
    expect(segunda).toHaveTextContent('Asistente')
    expect(segunda).toHaveTextContent('Sin vigencia')
    expect(segunda).toHaveTextContent('Cancelado')
    expect(segunda).toHaveTextContent('Jornada sin publicar')
    expect(segunda).toHaveTextContent('Motivo: «Se lesionó en el entrenamiento»')
    expect(segunda).not.toHaveTextContent('Automática')

    expect(screen.getByText('2 designaciones, de la más reciente a la más antigua')).toHaveAttribute(
      'aria-live',
      'polite',
    )
  })

  it('B-10.2 · DEC-264: muestra el total y la paginación pide la página 1', async () => {
    const usuario = userEvent.setup()
    responder((url) => {
      const numero = Number(new URLSearchParams(url.split('?')[1]).get('pagina'))
      return pagina([numero === 0 ? VIGENTE : RETIRADA], numero, 45)
    })
    montar(`${HISTORIAL}&arbitroId=a-ana`)

    expect(
      await screen.findByText('45 designaciones, de la más reciente a la más antigua'),
    ).toBeInTheDocument()
    const paginas = screen.getByRole('navigation', { name: 'Páginas del historial' })
    expect(paginas).toHaveTextContent('Página 1 de 3')

    await usuario.click(within(paginas).getByRole('button', { name: 'Siguiente' }))

    expect(await screen.findByText('Águilas vs Toros')).toBeInTheDocument()
    expect(paginas).toHaveTextContent('Página 2 de 3')
    expect(llamadasA('arbitros/').at(-1)).toBe('arbitros/a-ana/designaciones?pagina=1&tamano=20')
  })

  it('B-10.2 · DEC-264: «Sin vigencia» pide vigente=false y vuelve a la página 0', async () => {
    const usuario = userEvent.setup()
    responder((url) => {
      const numero = Number(new URLSearchParams(url.split('?')[1]).get('pagina'))
      return pagina([numero === 0 ? VIGENTE : RETIRADA], numero, 45)
    })
    montar(`${HISTORIAL}&arbitroId=a-ana`)
    const paginas = await screen.findByRole('navigation', { name: 'Páginas del historial' })
    await usuario.click(within(paginas).getByRole('button', { name: 'Siguiente' }))
    await waitFor(() => expect(paginas).toHaveTextContent('Página 2 de 3'))

    const filtro = screen.getByRole('group', { name: 'Filtrar por vigencia' })
    expect(within(filtro).getByRole('button', { name: 'Todas' })).toHaveAttribute(
      'aria-pressed',
      'true',
    )
    await usuario.click(within(filtro).getByRole('button', { name: 'Sin vigencia' }))

    expect(within(filtro).getByRole('button', { name: 'Sin vigencia' })).toHaveAttribute(
      'aria-pressed',
      'true',
    )
    await waitFor(() =>
      expect(llamadasA('arbitros/').at(-1)).toBe(
        'arbitros/a-ana/designaciones?vigente=false&pagina=0&tamano=20',
      ),
    )
  })

  it('B-10.2 · DEC-264: sin designaciones lo dice y, con filtro, ofrece «Ver todas»', async () => {
    const usuario = userEvent.setup()
    responder(() => pagina([]))
    montar(`${HISTORIAL}&arbitroId=a-ana`)

    expect(await screen.findByText('Este árbitro no tiene designaciones')).toBeInTheDocument()
    expect(screen.getByText('0 designaciones')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Ver todas' })).not.toBeInTheDocument()

    await usuario.click(screen.getByRole('button', { name: 'Vigentes' }))
    expect(
      await screen.findByText('Este árbitro no tiene designaciones con este filtro'),
    ).toBeInTheDocument()
    expect(llamadasA('arbitros/').at(-1)).toBe(
      'arbitros/a-ana/designaciones?vigente=true&pagina=0&tamano=20',
    )

    await usuario.click(screen.getByRole('button', { name: 'Ver todas' }))
    expect(await screen.findByText('Este árbitro no tiene designaciones')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Todas' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('B-10.2: un error 500 se muestra con «Reintentar» y al reintentar carga el historial', async () => {
    const usuario = userEvent.setup()
    let fallar = true
    responder(() => {
      if (fallar) {
        throw error(500, 'No se pudo consultar el historial.')
      }
      return pagina([VIGENTE])
    })
    montar(`${HISTORIAL}&arbitroId=a-ana`)

    expect(await screen.findByText('No se pudo consultar el historial.')).toBeInTheDocument()
    fallar = false
    await usuario.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByRole('list', { name: 'Designaciones del árbitro' })).toBeInTheDocument()
  })

  it('B-10.2 · DEC-265 · VAL-024: un árbitro que ya no está disponible se avisa y se quita de la URL', async () => {
    responder(() => {
      throw error(404, 'No existe.')
    })
    const { parametros } = montar(`${HISTORIAL}&arbitroId=a-viejo`)

    expect(await screen.findByText('Ese árbitro no está disponible.')).toHaveAttribute(
      'role',
      'status',
    )
    await waitFor(() => expect(parametros().get('arbitroId')).toBeNull())
    expect(parametros().get('vista')).toBe('historial')
    expect(screen.getByText('Elige un árbitro para ver su historial')).toBeInTheDocument()
    expect(llamadasA('arbitros/')).toEqual(['arbitros/a-viejo/designaciones?pagina=0&tamano=20'])
  })
})

function partido(
  id: string,
  local: string,
  visitante: string,
  cambios: Partial<PartidoDesignable> = {},
): PartidoDesignable {
  return {
    id,
    inicio: '2026-11-29T10:00:00-06:00',
    finBloque: '2026-11-29T12:00:00-06:00',
    estado: 'PROGRAMADO',
    cancha: ref('k1', 'Cancha 1'),
    equipoLocal: ref(`${id}-l`, local),
    equipoVisitante: ref(`${id}-v`, visitante),
    designable: true,
    central: null,
    asistentes: [],
    ...cambios,
  }
}

const JORNADA: DesignacionesJornada = {
  jornada: {
    id: 'j1',
    numero: 3,
    estadoPublicacion: 'PUBLICADO',
    grupo: ref('g1', 'Grupo A'),
    categoria: ref('c1', 'Libre'),
  },
  avance: { partidos: 2, conCentral: 0, asistentesCompletos: 0 },
  partidos: [
    partido('p2', 'Pumas', 'Lobos'),
    partido('p3', 'Águilas', 'Halcones', { estado: 'EN_CURSO', designable: false }),
  ],
}

const ACTUAL = historial('h-actual', {
  arbitro: { id: 'a-marta', nombre: 'Marta López', club: CLUB_SUR },
  designadoEn: '2026-11-27T12:00:00-06:00',
})
const ANTERIOR = historial('h-anterior', {
  vigente: false,
  motivoCambio: 'El árbitro central se lesionó',
  designadoEn: '2026-11-25T08:30:00-06:00',
})
const RESERVADO = historial('h-reservado', {
  funcion: 'ASISTENTE',
  arbitro: { id: 'a-oculto', nombre: null, club: CLUB_NORTE },
})

async function abrirHistorialPartido(respuesta: Responder) {
  const usuario = userEvent.setup()
  responder(respuesta, JORNADA)
  montar(`${RUTA_DESIGNACIONES}?jornadaId=j1`)
  await screen.findByRole('heading', { name: 'Jornada 3' })
  const boton = screen.getByRole('button', {
    name: 'Historial de designaciones de Pumas vs Lobos',
  })
  await usuario.click(boton)
  const dialogo = await screen.findByRole('dialog', { name: 'Historial de designaciones' })
  return { usuario, boton, dialogo }
}

describe('Historial de un partido en F-24 (B-10.2)', () => {
  beforeEach(() => {
    get.mockReset()
    post.mockReset()
    otorgar('LIGA', CONSULTAR, EDITAR)
  })

  it('B-10.2 · DEC-263: «Historial» de la tarjeta abre el diálogo y pide el historial del partido', async () => {
    const { dialogo } = await abrirHistorialPartido(() => pagina([ACTUAL, ANTERIOR]))

    expect(dialogo).toHaveAccessibleDescription('Pumas vs Lobos · Dom 29 nov 2026, 10:00')
    await within(dialogo).findByRole('list', { name: 'Designaciones de Pumas vs Lobos' })
    expect(llamadasA('partidos/')).toEqual(['partidos/p2/designaciones?pagina=0&tamano=20'])
  })

  it('B-10.2 · DEC-264 · RF-024: muestra al actual vigente y al anterior sin vigencia con su motivo, en el orden del backend', async () => {
    const { dialogo } = await abrirHistorialPartido(() => pagina([ACTUAL, ANTERIOR]))

    const lista = await within(dialogo).findByRole('list', {
      name: 'Designaciones de Pumas vs Lobos',
    })
    const [actual, anterior] = within(lista).getAllByRole('listitem')

    expect(actual).toHaveTextContent('Marta López')
    expect(actual).toHaveTextContent('Club Sur')
    expect(actual).toHaveTextContent('Vigente')
    expect(actual).not.toHaveTextContent('Motivo')
    expect(anterior).toHaveTextContent('Ana Ruiz')
    expect(anterior).toHaveTextContent('Club Norte')
    expect(anterior).toHaveTextContent('Sin vigencia')
    expect(anterior).toHaveTextContent('Motivo: «El árbitro central se lesionó»')
    expect(anterior).toHaveTextContent('Designado el Mié 25 nov 2026, 08:30')
    expect(within(dialogo).getByText('2 designaciones')).toBeInTheDocument()
  })

  it('B-10.2 · DEC-78: un árbitro sin nombre visible aparece como «Nombre reservado» con su club', async () => {
    const { dialogo } = await abrirHistorialPartido(() => pagina([RESERVADO]))

    const lista = await within(dialogo).findByRole('list', {
      name: 'Designaciones de Pumas vs Lobos',
    })
    expect(within(lista).getByRole('listitem')).toHaveTextContent('Nombre reservado')
    expect(within(lista).getByRole('listitem')).toHaveTextContent('Club Norte')
  })

  it('B-10.2: sin designaciones lo dice y Escape cierra el diálogo con el foco de vuelta en «Historial»', async () => {
    const { boton, dialogo } = await abrirHistorialPartido(() => pagina([]))

    expect(
      await within(dialogo).findByText('Este partido aún no tiene designaciones'),
    ).toBeInTheDocument()

    fireEvent(dialogo, new Event('cancel', { cancelable: true }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(boton).toHaveFocus()
  })

  it('B-10.2 · VAL-024: un partido que ya no está disponible lo avisa', async () => {
    const { dialogo } = await abrirHistorialPartido(() => {
      throw error(404, 'No existe.')
    })

    expect(await within(dialogo).findByText('El partido ya no está disponible.')).toHaveAttribute(
      'role',
      'status',
    )
    expect(within(dialogo).queryByRole('group', { name: 'Filtrar por vigencia' })).not.toBeInTheDocument()
  })

  it('B-10.2 · DEC-263: «Historial» también está en partidos no designables y sin permiso de editar', async () => {
    otorgar('LIGA', CONSULTAR)
    responder(() => pagina([]), JORNADA)
    montar(`${RUTA_DESIGNACIONES}?jornadaId=j1`)
    await screen.findByRole('heading', { name: 'Jornada 3' })

    expect(
      screen.getByRole('button', { name: 'Historial de designaciones de Águilas vs Halcones' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'Historial de designaciones de Pumas vs Lobos' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^Designar/ })).not.toBeInTheDocument()
    expect(llamadasA('partidos/')).toHaveLength(0)
  })
})

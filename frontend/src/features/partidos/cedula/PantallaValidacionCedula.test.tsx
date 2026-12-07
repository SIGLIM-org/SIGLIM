import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PantallaValidacionCedula } from '@/features/partidos/cedula/PantallaValidacionCedula'
import type { AccionCedula, Cedula, CedulaBandeja } from '@/features/partidos/cedula/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'
import type { Pagina } from '@/lib/api/tipos'

const { get, post, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-arbitro', nombreMostrado: 'Árbitro', correo: null },
      asignaciones: [],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get, post } }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({ useSesionActual: () => sesion }))

const LOCAL = { id: 'e1', nombre: 'Halcones' }
const VISITANTE = { id: 'e2', nombre: 'Toros' }
const AHORA = Date.parse('2031-03-10T12:00:00-06:00')

function cedula(cambios: Partial<Cedula> = {}): Cedula {
  return {
    id: 'c1',
    partido: { id: 'p1', equipoLocal: LOCAL, equipoVisitante: VISITANTE, inicio: '2031-03-09T10:00:00-06:00', estado: 'EN_CURSO' },
    estado: 'PENDIENTE_VALIDACION',
    capturista: { id: 'perfil-capturista', nombre: 'Martín Salgado' },
    marcador: { golesLocal: 2, golesVisitante: 1, penalesLocal: null, penalesVisitante: null, noPresentado: null, porDefault: false, valorDemo: false },
    alineaciones: [
      { id: 'a1', registroJugadorId: 'r1', personaId: 'pe1', nombre: 'Ana López', equipoId: 'e1', numeroPlayera: 10, titular: true, categoriaSuperior: false },
      { id: 'a3', registroJugadorId: 'r3', personaId: 'pe3', nombre: 'Ciro Paz', equipoId: 'e1', numeroPlayera: null, titular: false, categoriaSuperior: true },
      { id: 'a4', registroJugadorId: 'r4', personaId: 'pe4', nombre: 'Dana Gil', equipoId: 'e2', numeroPlayera: 9, titular: true, categoriaSuperior: false },
    ],
    eventos: [{ id: 'ev1', tipo: 'GOL', minuto: 18, equipoId: 'e1', jugador: { id: 'a1', nombre: 'Ana López' }, entra: null, observaciones: null }],
    incidencias: [],
    observaciones: 'Cancha en buen estado.',
    enviadaEn: '2031-03-09T12:00:00-06:00',
    // Faltan 5 h respecto de AHORA.
    plazoVenceEn: '2031-03-10T17:00:00-06:00',
    devueltaObservaciones: null,
    plazoVencido: false,
    aprobadaPor: null,
    aprobadaEn: null,
    aprobadaPorComision: false,
    ...cambios,
  }
}

function fila(acciones: AccionCedula[], partidoId = 'p1'): CedulaBandeja {
  return {
    id: `c-${partidoId}`,
    estado: 'PENDIENTE_VALIDACION',
    partido: {
      id: partidoId, inicio: '2031-03-09T10:00:00-06:00', estado: 'EN_CURSO', cancha: { id: 'k1', nombre: 'Cancha Norte' },
      categoria: { id: 'ca1', nombre: 'Primera' }, grupo: { id: 'g1', nombre: 'A' }, jornada: { id: 'j1', numero: 3 },
      equipoLocal: LOCAL, equipoVisitante: VISITANTE,
    },
    marcador: { golesLocal: 2, golesVisitante: 1, penalesLocal: null, penalesVisitante: null, porDefault: false },
    enviadaEn: '2031-03-09T12:00:00-06:00',
    plazoVenceEn: '2031-03-10T17:00:00-06:00',
    plazoVencido: false,
    capturista: { id: 'perfil-capturista', nombre: null },
    acciones,
  }
}

const pagina = (contenido: CedulaBandeja[]): Pagina<CedulaBandeja> => ({
  contenido, pagina: 0, tamano: 100, totalElementos: contenido.length, totalPaginas: contenido.length ? 1 : 0,
})

function otorgar(...codigos: string[]) {
  sesion.yo.permisos = codigos.map((codigo) => ({ codigo, modulo: 'M-08', ambito: 'PROPIO', clubId: null }))
}

function responder(actual: Cedula | ApiError, bandeja: CedulaBandeja[] = []) {
  get.mockImplementation((ruta: string) => {
    if (ruta === 'partidos/p1/cedula') {
      return actual instanceof ApiError ? Promise.reject(actual) : Promise.resolve(actual)
    }
    if (ruta.startsWith('cedulas?')) return Promise.resolve(pagina(bandeja))
    return Promise.reject(new Error(`ruta inesperada ${ruta}`))
  })
}

function montar() {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  const router = createMemoryRouter([{ path: '/app/partidos/:partidoId/validacion', element: <PantallaValidacionCedula /> }], {
    initialEntries: ['/app/partidos/p1/validacion'],
  })

  return render(
    <QueryClientProvider client={cliente}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
}

const problema = (status: number, codigo: string, detail: string, errores?: { campo: string; mensaje: string }[]) =>
  new ApiError({ title: 'Error', status, codigo, detail, errores })

const pedidasDeCedula = () => get.mock.calls.filter(([ruta]) => ruta === 'partidos/p1/cedula').length

beforeEach(() => {
  vi.resetAllMocks()
  vi.spyOn(Date, 'now').mockReturnValue(AHORA)
  otorgar('partidos.partido:CONSULTAR', 'partidos.cedula:CONSULTAR', 'partidos.cedula:APROBAR')
})

afterEach(() => {
  vi.restoreAllMocks()
})

describe('PantallaValidacionCedula (F-27, H-17.3)', () => {
  it('H-17.3 · criterio 1 · RF-048: el central ve la cédula y la aprueba tras confirmar en el modal', async () => {
    const usuario = userEvent.setup()
    responder(cedula(), [fila(['APROBAR', 'DEVOLVER'])])
    post.mockResolvedValue(cedula({ estado: 'APROBADA', aprobadaPor: { id: 'perfil-arbitro', nombre: 'Árbitro' }, aprobadaEn: '2031-03-10T12:00:00-06:00' }))
    montar()

    expect(await screen.findByRole('heading', { level: 1, name: 'Validación de la cédula' })).toBeInTheDocument()
    expect(screen.getByText('Quedan 5 h')).toBeInTheDocument()
    const marcador = screen.getByRole('region', { name: 'Marcador' })
    expect(within(marcador).getByText('2')).toBeInTheDocument()
    expect(within(marcador).getByText('1')).toBeInTheDocument()
    const local = screen.getByRole('region', { name: 'Halcones' })
    expect(within(local).getByRole('list', { name: /Titulares/ })).toHaveTextContent('Ana López')
    expect(within(local).getByRole('list', { name: /Suplentes/ })).toHaveTextContent('Ciro Paz')
    expect(within(local).getByText('Categoría superior')).toBeInTheDocument()
    expect(within(screen.getByRole('region', { name: 'Eventos del partido' })).getByText(/Ana López/)).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Observaciones del capturista' })).toHaveValue('Cancha en buen estado.')

    await usuario.click(await screen.findByRole('button', { name: 'Aprobar cédula' }))
    const dialogo = screen.getByRole('dialog', { name: '¿Aprobar la cédula?' })
    expect(within(dialogo).getByText(/No se puede deshacer desde aquí/)).toBeInTheDocument()
    expect(within(dialogo).getByText('Halcones')).toBeInTheDocument()
    expect(within(dialogo).getByRole('button', { name: 'Cancelar' })).toHaveFocus()

    await usuario.click(within(dialogo).getByRole('button', { name: 'Cancelar' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(post).not.toHaveBeenCalled()

    await usuario.click(screen.getByRole('button', { name: 'Aprobar cédula' }))
    await usuario.click(screen.getByRole('button', { name: 'Aprobar y oficializar' }))

    await waitFor(() => expect(post).toHaveBeenCalledWith('cedulas/c1/aprobacion', {}))
    expect(await screen.findByRole('status')).toHaveTextContent('Cédula aprobada. El resultado ya es oficial.')
    expect(screen.getByText('Aprobada', { selector: 'span' })).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('H-17.3 · criterio 2 · DEC-238: la devolución valida de 10 a 1000 caracteres y envía el texto recortado', async () => {
    const usuario = userEvent.setup()
    responder(cedula(), [fila(['APROBAR', 'DEVOLVER'])])
    post.mockResolvedValue(cedula({ estado: 'DEVUELTA', devueltaObservaciones: 'Falta el gol del minuto 80' }))
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Devolver' }))
    const campo = screen.getByLabelText(/Observaciones para el capturista/)
    expect(campo).toHaveAttribute('maxlength', '1000')

    await usuario.type(campo, '123456789')
    await usuario.click(screen.getByRole('button', { name: 'Devolver al capturista' }))
    expect(post).not.toHaveBeenCalled()
    expect(campo).toHaveAttribute('aria-invalid', 'true')

    await usuario.clear(campo)
    await usuario.type(campo, '            ')
    await usuario.click(screen.getByRole('button', { name: 'Devolver al capturista' }))
    expect(post).not.toHaveBeenCalled()

    await usuario.clear(campo)
    await usuario.type(campo, '  Falta el gol del minuto 80  ')
    await usuario.click(screen.getByRole('button', { name: 'Devolver al capturista' }))

    await waitFor(() => expect(post).toHaveBeenCalledWith('cedulas/c1/devolucion', { observaciones: 'Falta el gol del minuto 80' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Cédula devuelta al capturista.')
    expect(screen.getByText('Falta el gol del minuto 80')).toBeInTheDocument()
  })

  it('H-17.3 · criterio 2 · DEC-239: un 400 RF-123 del backend se muestra en el campo con el modal abierto', async () => {
    const usuario = userEvent.setup()
    responder(cedula(), [fila(['APROBAR', 'DEVOLVER'])])
    post.mockRejectedValue(
      problema(400, 'RF-123', 'Las observaciones deben tener de 10 a 1000 caracteres.', [
        { campo: 'observaciones', mensaje: 'Las observaciones deben tener de 10 a 1000 caracteres.' },
      ]),
    )
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Devolver' }))
    await usuario.type(screen.getByLabelText(/Observaciones para el capturista/), 'Texto suficiente')
    await usuario.click(screen.getByRole('button', { name: 'Devolver al capturista' }))

    const dialogo = await screen.findByRole('dialog', { name: 'Devolver la cédula' })
    expect(await within(dialogo).findByRole('alert')).toHaveTextContent('Las observaciones deben tener de 10 a 1000 caracteres.')
    expect(within(dialogo).getByLabelText(/Observaciones para el capturista/)).toHaveAttribute('aria-invalid', 'true')

    await usuario.type(within(dialogo).getByLabelText(/Observaciones para el capturista/), ' más')
    expect(within(dialogo).queryByRole('alert')).not.toBeInTheDocument()
    expect(within(dialogo).getByLabelText(/Observaciones para el capturista/)).toHaveAttribute('aria-invalid', 'false')
  })

  it('H-17.3 · criterio 3 · DEC-235: sin fila en la bandeja (asistente o quien capturó) no hay botones y se explica', async () => {
    responder(cedula(), [fila(['APROBAR', 'DEVOLVER'], 'otro')])
    montar()

    expect(await screen.findByText(/Solo el árbitro central designado puede validar esta cédula/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Aprobar cédula' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Devolver' })).not.toBeInTheDocument()
    expect(get).toHaveBeenCalledWith('cedulas?estado=PENDIENTE_VALIDACION&tamano=100')
  })

  it('H-17.3 · DEC-235: fuera de PENDIENTE_VALIDACION no se pide la bandeja', async () => {
    responder(cedula({ estado: 'EN_CAPTURA', enviadaEn: null, plazoVenceEn: null }))
    montar()

    expect(await screen.findByText(/La cédula todavía está en captura/)).toBeInTheDocument()
    expect(get.mock.calls.some(([ruta]) => String(ruta).startsWith('cedulas?'))).toBe(false)
  })

  it('H-17.3 · criterio 4 · RF-124: la Comisión aprueba la cédula vencida con el texto de la Comisión', async () => {
    const usuario = userEvent.setup()
    otorgar('partidos.cedula:CONSULTAR', 'partidos.cedula:APROBAR_VENCIDA')
    responder(cedula({ plazoVencido: true, plazoVenceEn: '2031-03-10T10:00:00-06:00' }), [fila(['APROBAR_VENCIDA'])])
    post.mockResolvedValue(cedula({ estado: 'APROBADA', aprobadaPorComision: true, plazoVencido: true, aprobadaEn: '2031-03-10T12:00:00-06:00' }))
    montar()

    expect(await screen.findByText('Venció hace 2 h')).toBeInTheDocument()
    await usuario.click(await screen.findByRole('button', { name: 'Aprobar por plazo vencido' }))
    expect(get).toHaveBeenCalledWith('cedulas?estado=PENDIENTE_VALIDACION&plazoVencido=true&tamano=100')
    const dialogo = screen.getByRole('dialog', { name: '¿Aprobar la cédula?' })
    expect(within(dialogo).getByText(/aprobada por la Comisión de Arbitraje porque venció el plazo/)).toBeInTheDocument()

    await usuario.click(within(dialogo).getByRole('button', { name: 'Aprobar y oficializar' }))
    await waitFor(() => expect(post).toHaveBeenCalledWith('cedulas/c1/aprobacion', {}))
    expect(await screen.findByText(/Aprobada por la Comisión de Arbitraje/)).toBeInTheDocument()
  })

  it('H-17.3 · criterio 4 · DEC-235: la Comisión sin el plazo vencido no ve el botón ni pide la bandeja', async () => {
    otorgar('partidos.cedula:CONSULTAR', 'partidos.cedula:APROBAR_VENCIDA')
    responder(cedula())
    montar()

    expect(await screen.findByText(/Solo el árbitro central designado/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Aprobar por plazo vencido' })).not.toBeInTheDocument()
    expect(get.mock.calls.some(([ruta]) => String(ruta).startsWith('cedulas?'))).toBe(false)
  })

  it.each([
    [problema(403, 'VAL-021', 'Quien capturó la cédula no puede aprobarla.')],
    [problema(409, 'RF-124', 'La Comisión puede aprobar a partir del 12/03/2031 a las 10:30.')],
    [problema(409, 'RF-127', 'El partido ya no está en curso.')],
  ])('H-17.3 · DEC-239: %s cierra el modal, muestra el detail y vuelve a pedir la cédula', async (error) => {
    const usuario = userEvent.setup()
    responder(cedula(), [fila(['APROBAR', 'DEVOLVER'])])
    post.mockRejectedValue(error)
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Aprobar cédula' }))
    const antes = pedidasDeCedula()
    await usuario.click(screen.getByRole('button', { name: 'Aprobar y oficializar' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(error.problema.detail)
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await waitFor(() => expect(pedidasDeCedula()).toBeGreaterThan(antes))
  })

  it('H-17.3 · DEC-239: sin respuesta, el modal sigue abierto con el mensaje genérico', async () => {
    const usuario = userEvent.setup()
    responder(cedula(), [fila(['APROBAR', 'DEVOLVER'])])
    post.mockRejectedValue(new TypeError('Failed to fetch'))
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Aprobar cédula' }))
    await usuario.click(screen.getByRole('button', { name: 'Aprobar y oficializar' }))

    const dialogo = screen.getByRole('dialog', { name: '¿Aprobar la cédula?' })
    expect(await within(dialogo).findByRole('alert')).toHaveTextContent(
      'No se pudo completar la operación. Revisa tu conexión e intenta de nuevo.',
    )
    expect(within(dialogo).getByRole('button', { name: 'Aprobar y oficializar' })).toBeEnabled()
  })

  it('H-17.3 · DEC-236: devuelta muestra las observaciones del árbitro, sin botones', async () => {
    responder(cedula({ estado: 'DEVUELTA', devueltaObservaciones: 'Falta el gol del minuto 80' }))
    montar()

    expect(await screen.findByText('Devuelta al capturista con estas observaciones:')).toBeInTheDocument()
    expect(screen.getByText('Falta el gol del minuto 80')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Aprobar/ })).not.toBeInTheDocument()
  })

  it('H-17.3 · RF-124: aprobada por la Comisión lo dice', async () => {
    responder(cedula({ estado: 'APROBADA', aprobadaPorComision: true, plazoVencido: true, aprobadaEn: '2031-03-10T11:00:00-06:00' }))
    montar()

    expect(await screen.findByText(/Aprobada por la Comisión de Arbitraje \(venció el plazo del árbitro\)/)).toBeInTheDocument()
  })

  it('H-17.3 · VAL-024: un 404 muestra el error sin decir si existe', async () => {
    responder(problema(404, 'NO_ENCONTRADO', 'El recurso no existe o no tienes acceso a él.'))
    montar()

    expect(await screen.findByText(/No encontramos esta información/)).toBeInTheDocument()
  })

  it('H-17.3 · VAL-015: sin partidos.cedula:CONSULTAR muestra la 403 sin pedir la cédula', () => {
    otorgar('partidos.partido:CONSULTAR')
    montar()

    expect(screen.getByRole('heading', { name: /permiso/i })).toBeInTheDocument()
    expect(get).not.toHaveBeenCalled()
  })
})

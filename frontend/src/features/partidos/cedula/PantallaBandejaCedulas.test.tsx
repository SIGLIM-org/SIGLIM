import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PantallaBandejaCedulas } from '@/features/partidos/cedula/PantallaBandejaCedulas'
import type { AccionCedula, CedulaBandeja } from '@/features/partidos/cedula/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'
import type { Pagina } from '@/lib/api/tipos'

const { get, post, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-comision', nombreMostrado: 'Comisión', correo: null },
      asignaciones: [],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get, post } }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({ useSesionActual: () => sesion }))

const AHORA = Date.parse('2031-03-10T12:00:00-06:00')

function fila(partidoId: string, acciones: AccionCedula[], cambios: Partial<CedulaBandeja> = {}): CedulaBandeja {
  return {
    id: `c${partidoId.slice(1)}`,
    estado: 'PENDIENTE_VALIDACION',
    partido: {
      id: partidoId, inicio: '2031-03-08T10:00:00-06:00', estado: 'EN_CURSO', cancha: { id: 'k1', nombre: 'Cancha Norte' },
      categoria: { id: 'ca1', nombre: 'Primera' }, grupo: { id: 'g1', nombre: 'Grupo A' }, jornada: { id: 'j1', numero: 3 },
      equipoLocal: { id: 'e1', nombre: 'Halcones' }, equipoVisitante: { id: 'e2', nombre: 'Toros' },
    },
    marcador: { golesLocal: 2, golesVisitante: 1, penalesLocal: null, penalesVisitante: null, porDefault: false },
    enviadaEn: '2031-03-08T12:00:00-06:00',
    plazoVenceEn: '2031-03-10T10:00:00-06:00',
    plazoVencido: true,
    capturista: { id: 'perfil-capturista', nombre: 'Martín Salgado' },
    acciones,
    ...cambios,
  }
}

const pagina = (contenido: CedulaBandeja[], totalElementos = contenido.length): Pagina<CedulaBandeja> => ({
  contenido, pagina: 0, tamano: 20, totalElementos, totalPaginas: totalElementos ? Math.ceil(totalElementos / 20) : 0,
})

function otorgar(...codigos: string[]) {
  sesion.yo.permisos = codigos.map((codigo) => ({ codigo, modulo: 'M-08', ambito: 'LIGA', clubId: null }))
}

/** Responde la bandeja según `plazoVencido`; el tamaño 1 es el contador de la otra pestaña. */
function responder(vencidas: Pagina<CedulaBandeja> | ApiError, enPlazo: Pagina<CedulaBandeja> = pagina([], 4)) {
  get.mockImplementation((ruta: string) => {
    const respuesta = ruta.includes('plazoVencido=true') ? vencidas : enPlazo
    return respuesta instanceof ApiError ? Promise.reject(respuesta) : Promise.resolve(respuesta)
  })
}

function Ubicacion() {
  const { search } = useLocation()
  return <span data-testid="ubicacion">{search}</span>
}

function montar(ruta = '/app/cedulas') {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  const router = createMemoryRouter(
    [{ path: '/app/cedulas', element: <><PantallaBandejaCedulas /><Ubicacion /></> }],
    { initialEntries: [ruta] },
  )

  return render(
    <QueryClientProvider client={cliente}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
}

const pedidasVencidas = () => get.mock.calls.filter(([ruta]) => String(ruta).includes('plazoVencido=true&pagina=0&tamano=20')).length

beforeEach(() => {
  vi.resetAllMocks()
  vi.spyOn(Date, 'now').mockReturnValue(AHORA)
  otorgar('partidos.cedula:CONSULTAR', 'partidos.cedula:APROBAR_VENCIDA')
})

afterEach(() => {
  vi.restoreAllMocks()
})

describe('PantallaBandejaCedulas (F-28, H-17.3)', () => {
  it('H-17.3 · DEC-240: ?plazoVencido=true abre «Plazo vencido» con los contadores de las dos pestañas', async () => {
    responder(pagina([fila('p1', ['APROBAR_VENCIDA'])], 3))
    montar('/app/cedulas?plazoVencido=true')

    expect(await screen.findByRole('heading', { level: 1, name: 'Cédulas por validar' })).toBeInTheDocument()
    const vencidas = screen.getByRole('tab', { name: /Plazo vencido/ })
    expect(vencidas).toHaveAttribute('aria-selected', 'true')
    await waitFor(() => expect(vencidas).toHaveTextContent('3'))
    await waitFor(() => expect(screen.getByRole('tab', { name: /En plazo/ })).toHaveTextContent('4'))
    expect(get).toHaveBeenCalledWith('cedulas?estado=PENDIENTE_VALIDACION&plazoVencido=true&pagina=0&tamano=20')
    expect(get).toHaveBeenCalledWith('cedulas?estado=PENDIENTE_VALIDACION&plazoVencido=false&tamano=1')
    expect(screen.getByRole('table', { name: /Cédulas pendientes de validación/ })).toBeInTheDocument()
    expect(screen.getByText('Venció hace 2 h')).toBeInTheDocument()
  })

  it('H-17.3 · DEC-240: sin parámetro, con APROBAR_VENCIDA abre «Plazo vencido»', async () => {
    responder(pagina([]))
    montar()

    expect(await screen.findByRole('tab', { name: /Plazo vencido/ })).toHaveAttribute('aria-selected', 'true')
    expect(await screen.findByText('No hay cédulas con el plazo vencido')).toBeInTheDocument()
  })

  it('H-17.3 · DEC-240: solo con APROBAR abre «En plazo» y cambiar de pestaña cambia la URL', async () => {
    const usuario = userEvent.setup()
    otorgar('partidos.cedula:CONSULTAR', 'partidos.cedula:APROBAR')
    responder(pagina([]), pagina([]))
    montar()

    expect(await screen.findByRole('tab', { name: /En plazo/ })).toHaveAttribute('aria-selected', 'true')
    expect(await screen.findByText('No hay cédulas pendientes en plazo')).toBeInTheDocument()

    await usuario.click(screen.getByRole('tab', { name: /Plazo vencido/ }))

    expect(screen.getByRole('tab', { name: /Plazo vencido/ })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByTestId('ubicacion')).toHaveTextContent('?plazoVencido=true')
  })

  it('H-17.3 · criterio 4 · RF-124: «Aprobar» de una fila vencida abre el modal de la Comisión y aprueba', async () => {
    const usuario = userEvent.setup()
    responder(pagina([fila('p1', ['APROBAR_VENCIDA'])]))
    post.mockResolvedValue({})
    montar('/app/cedulas?plazoVencido=true')

    await usuario.click(await screen.findByRole('button', { name: 'Aprobar la cédula de Halcones vs. Toros' }))
    const dialogo = screen.getByRole('dialog', { name: '¿Aprobar la cédula?' })
    expect(within(dialogo).getByText(/aprobada por la Comisión de Arbitraje porque venció el plazo/)).toBeInTheDocument()

    const antes = pedidasVencidas()
    await usuario.click(within(dialogo).getByRole('button', { name: 'Aprobar y oficializar' }))

    await waitFor(() => expect(post).toHaveBeenCalledWith('cedulas/c1/aprobacion', {}))
    expect(await screen.findByRole('status')).toHaveTextContent('Cédula aprobada. El resultado ya es oficial.')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await waitFor(() => expect(pedidasVencidas()).toBeGreaterThan(antes))
  })

  it('H-17.3 · DEC-240: con APROBAR enlaza a «Validar»; sin acciones, a «Ver cédula»', async () => {
    otorgar('partidos.cedula:CONSULTAR', 'partidos.cedula:APROBAR')
    responder(pagina([]), pagina([fila('p1', ['APROBAR', 'DEVOLVER'], { plazoVencido: false }), fila('p2', [], { plazoVencido: false })]))
    montar('/app/cedulas?plazoVencido=false')

    expect(await screen.findByRole('link', { name: /^Validar/ })).toHaveAttribute('href', '/app/partidos/p1/validacion')
    expect(screen.getByRole('link', { name: /^Ver cédula/ })).toHaveAttribute('href', '/app/partidos/p2/validacion')
    expect(screen.queryByRole('button', { name: /Aprobar/ })).not.toBeInTheDocument()
  })

  it('H-17.3 · DEC-239: un 409 RF-123 al aprobar (otro ya la aprobó) avisa y vuelve a pedir la bandeja', async () => {
    const usuario = userEvent.setup()
    responder(pagina([fila('p1', ['APROBAR_VENCIDA'])]))
    post.mockRejectedValue(
      new ApiError({ title: 'Conflicto', status: 409, codigo: 'RF-123', detail: 'Solo se aprueba una cédula pendiente de validación; esta está aprobada.' }),
    )
    montar('/app/cedulas?plazoVencido=true')

    await usuario.click(await screen.findByRole('button', { name: /Aprobar la cédula de/ }))
    const antes = pedidasVencidas()
    await usuario.click(screen.getByRole('button', { name: 'Aprobar y oficializar' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('esta está aprobada')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await waitFor(() => expect(pedidasVencidas()).toBeGreaterThan(antes))
  })

  it('H-17.3 · VAL-015: un 403 de la bandeja muestra ErrorConsulta', async () => {
    responder(new ApiError({ title: 'Prohibido', status: 403, codigo: 'VAL-015', detail: 'No tienes permiso para consultar cédulas.' }))
    montar('/app/cedulas?plazoVencido=true')

    expect(await screen.findByText('No tienes permiso para consultar esto')).toBeInTheDocument()
  })

  it('H-17.3 · VAL-015: sin partidos.cedula:CONSULTAR muestra la 403 sin pedir la bandeja', () => {
    otorgar('partidos.cedula:APROBAR_VENCIDA')
    montar()

    expect(screen.getByRole('heading', { name: /permiso/i })).toBeInTheDocument()
    expect(get).not.toHaveBeenCalled()
  })
})

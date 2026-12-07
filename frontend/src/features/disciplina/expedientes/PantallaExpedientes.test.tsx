import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { pagina, permisos, resumen } from '@/features/disciplina/expedientes/datosPruebaExpedientes'
import { PantallaExpedientes } from '@/features/disciplina/expedientes/PantallaExpedientes'
import type { ExpedienteResumen } from '@/features/disciplina/expedientes/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'
import type { Pagina } from '@/lib/api/tipos'

const { get, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-comision', nombreMostrado: 'Comisión', correo: null },
      asignaciones: [],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get } }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({ useSesionActual: () => sesion }))

/** Responde según `estado`; `tamano=1` son los contadores de las pestañas. */
function responder(porEstado: Record<string, Pagina<ExpedienteResumen> | ApiError>) {
  get.mockImplementation((ruta: string) => {
    const estado = new URLSearchParams(ruta.split('?')[1]).get('estado') ?? ''
    const respuesta = porEstado[estado] ?? pagina([])
    return respuesta instanceof ApiError ? Promise.reject(respuesta) : Promise.resolve(respuesta)
  })
}

function Ubicacion() {
  const { search } = useLocation()
  return <span data-testid="ubicacion">{search}</span>
}

function montar(ruta = '/app/disciplina/expedientes') {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const router = createMemoryRouter(
    [{ path: '/app/disciplina/expedientes', element: <><PantallaExpedientes /><Ubicacion /></> }],
    { initialEntries: [ruta] },
  )
  return render(
    <QueryClientProvider client={cliente}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.resetAllMocks()
  vi.spyOn(Date, 'now').mockReturnValue(Date.parse('2035-09-10T12:00:00-06:00'))
  sesion.yo.permisos = permisos('disciplina.expediente:CONSULTAR', 'disciplina.expediente:RESOLVER')
})

afterEach(() => vi.restoreAllMocks())

describe('PantallaExpedientes (F-30, H-27.3)', () => {
  it('RF-057 · RF-058: abre «Abiertos» con folio, partido, incidencia, involucrados, antigüedad y contadores', async () => {
    responder({ ABIERTO: pagina([resumen('x1')], 2), EN_REVISION: pagina([], 5), RESUELTO: pagina([], 18) })
    montar()

    expect(await screen.findByRole('heading', { level: 1, name: 'Expedientes disciplinarios' })).toBeInTheDocument()
    const abiertos = screen.getByRole('tab', { name: /Abiertos/ })
    expect(abiertos).toHaveAttribute('aria-selected', 'true')
    await waitFor(() => expect(abiertos).toHaveTextContent('2'))
    await waitFor(() => expect(screen.getByRole('tab', { name: /En revisión/ })).toHaveTextContent('5'))
    expect(get).toHaveBeenCalledWith('expedientes?estado=ABIERTO&pagina=0&tamano=20')

    const fila = screen.getByRole('row', { name: /EXP-2035-0001/ })
    expect(within(fila).getByText('Halcones Primera vs. Toros Primera')).toBeInTheDocument()
    expect(within(fila).getByText(/Expulsión/)).toBeInTheDocument()
    expect(within(fila).getByText('Miguel Pantoja')).toBeInTheDocument()
    expect(within(fila).getByText('3 días')).toBeInTheDocument()
    expect(within(fila).getByRole('link', { name: 'Revisar el expediente EXP-2035-0001' }))
      .toHaveAttribute('href', '/app/disciplina/expedientes/x1')
  })

  it('cambiar de pestaña guarda el estado en la URL; un resuelto se «Ve», no se revisa', async () => {
    const usuario = userEvent.setup()
    responder({ ABIERTO: pagina([]), RESUELTO: pagina([resumen('x3', { estado: 'RESUELTO' })]) })
    montar()

    expect(await screen.findByText('No hay expedientes abiertos')).toBeInTheDocument()
    await usuario.click(screen.getByRole('tab', { name: /Resueltos/ }))

    expect(await screen.findByRole('link', { name: 'Ver el expediente EXP-2035-0003' })).toBeInTheDocument()
    expect(screen.getByTestId('ubicacion')).toHaveTextContent('?estado=RESUELTO')
  })

  it('RNF-012: un involucrado que la sesión no puede ver no muestra su nombre', async () => {
    responder({ ABIERTO: pagina([resumen('x1', { involucrados: [{ personaId: 'p9', equipoId: null, nombre: null }] })]) })
    montar()

    expect(await screen.findByText('Persona sin acceso a sus datos')).toBeInTheDocument()
  })

  it('VAL-015: un 403 muestra la causa sin reintentar', async () => {
    responder({
      ABIERTO: new ApiError({ title: 'Prohibido', status: 403, codigo: 'VAL-015', detail: 'Tu cuenta no tiene el permiso necesario.' }),
    })
    montar('/app/disciplina/expedientes?estado=ABIERTO')

    expect(await screen.findByText('No tienes permiso para consultar esto')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Reintentar' })).not.toBeInTheDocument()
  })

  it('sin disciplina.expediente:CONSULTAR no consulta y muestra la página sin permiso', () => {
    sesion.yo.permisos = permisos('disciplina.catalogo:EDITAR')
    montar()

    expect(get).not.toHaveBeenCalled()
  })
})

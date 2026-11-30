import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { expediente, permisos } from '@/features/disciplina/expedientes/datosPruebaExpedientes'
import { PantallaDetalleExpediente } from '@/features/disciplina/expedientes/PantallaDetalleExpediente'
import type { Expediente } from '@/features/disciplina/expedientes/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'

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

function montar(datos: Expediente | ApiError) {
  get.mockImplementation((ruta: string) =>
    ruta.endsWith('/evidencias')
      ? Promise.resolve([])
      : datos instanceof ApiError
        ? Promise.reject(datos)
        : Promise.resolve(datos),
  )
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  const router = createMemoryRouter(
    [{ path: '/app/disciplina/expedientes/:expedienteId', element: <PantallaDetalleExpediente /> }],
    { initialEntries: ['/app/disciplina/expedientes/x1'] },
  )
  return render(
    <QueryClientProvider client={cliente}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.resetAllMocks()
  sesion.yo.permisos = permisos('disciplina.expediente:CONSULTAR', 'disciplina.expediente:RESOLVER')
})

describe('PantallaDetalleExpediente (F-30, H-27.3)', () => {
  it('RF-062: un expediente abierto se pasa a revisión con su acción y lo confirma', async () => {
    const usuario = userEvent.setup()
    post.mockResolvedValue(expediente({ estado: 'EN_REVISION', acciones: ['RESOLVER'] }))
    montar(expediente({ estado: 'ABIERTO', acciones: ['INICIAR_REVISION'] }))

    expect(await screen.findByRole('heading', { level: 1, name: 'Expediente EXP-2035-0001' })).toBeInTheDocument()
    expect(screen.getByText('Abierto')).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Iniciar revisión' }))

    expect(post).toHaveBeenCalledWith('expedientes/x1/revision', {})
    expect(await screen.findByRole('status')).toHaveTextContent('Revisión iniciada.')
    expect(screen.getByRole('link', { name: 'Resolver expediente' }))
      .toHaveAttribute('href', '/app/disciplina/expedientes/x1/resolucion')
  })

  it('RF-062: si otro integrante ya lo movió (409), muestra la causa', async () => {
    const usuario = userEvent.setup()
    post.mockRejectedValue(new ApiError({ title: 'Conflicto', status: 409, codigo: 'RF-062',
      detail: 'Solo se inicia la revisión de un expediente abierto; este está en revisión.' }))
    montar(expediente({ estado: 'ABIERTO', acciones: ['INICIAR_REVISION'] }))

    await usuario.click(await screen.findByRole('button', { name: 'Iniciar revisión' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('este está en revisión')
  })

  it('RF-058 · RF-063 · RF-065: muestra la incidencia, los involucrados y la resolución con la vigencia, sin edición', async () => {
    montar(expediente({
      estado: 'RESUELTO',
      acciones: [],
      resoluciones: [{
        id: 'r1', instancia: 'PRIMERA', articulo: { id: 'a1', numero: '48', descripcion: 'Juego brusco grave' },
        fundamentos: 'Conducta acreditada.', sinSancion: false, resueltaEn: '2035-09-09T18:00:00-06:00',
        sanciones: [{
          id: 's1', tipo: 'SUSPENSION_PARTIDOS', sujeto: 'JUGADOR', efecto: 'HACIA_ADELANTE',
          persona: { id: 'p1', nombre: 'Miguel Pantoja' }, equipo: null, club: null, partidos: 3, partidosCumplidos: 1,
          puntos: null, monto: null, vigenteDesde: '2035-09-09', vigenteHasta: null, estado: 'VIGENTE',
          expediente: { id: 'x1', folio: 'EXP-2035-0001' }, articulo: null,
        }],
      }],
    }))

    expect(await screen.findByRole('heading', { name: 'Incidencia de la cédula' })).toBeInTheDocument()
    expect(screen.getByText('Minuto 75')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Ver partido/ })).toHaveAttribute('href', '/app/partidos/pa1')
    const sanciones = screen.getByRole('table', { name: 'Sanciones de la resolución' })
    expect(within(sanciones).getByText('1 de 3 partidos')).toBeInTheDocument()
    expect(within(sanciones).getByText('Desde 9 sep 2035, por partidos')).toBeInTheDocument()
    expect(screen.getByText('Las resoluciones no se modifican.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Iniciar revisión' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Resolver expediente' })).not.toBeInTheDocument()
  })

  it('VAL-024: fuera de ámbito o inexistente responde lo mismo, con regreso a la bandeja', async () => {
    montar(new ApiError({ title: 'No encontrado', status: 404, codigo: 'NO_ENCONTRADO', detail: 'No existe.' }))

    expect(await screen.findByText(/No encontramos esta información/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver a expedientes' })).toHaveAttribute('href', '/app/disciplina/expedientes')
  })

  it('sin RESOLVER se consulta pero no se ofrece ninguna acción', async () => {
    sesion.yo.permisos = permisos('disciplina.expediente:CONSULTAR')
    montar(expediente({ estado: 'ABIERTO', acciones: [] }))

    expect(await screen.findByRole('heading', { level: 1 })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Iniciar revisión' })).not.toBeInTheDocument()
  })
})

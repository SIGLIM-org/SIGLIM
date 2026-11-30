import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { articulo, expediente, permisos } from '@/features/disciplina/expedientes/datosPruebaExpedientes'
import { PantallaResolverExpediente } from '@/features/disciplina/expedientes/PantallaResolverExpediente'
import type { Expediente } from '@/features/disciplina/expedientes/tipos'
import type { Articulo } from '@/features/disciplina/tipos'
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

const FUNDAMENTOS = 'Entrada con fuerza excesiva acreditada en el informe arbitral.'
const catalogo: Articulo[] = [
  articulo(),
  articulo({ id: 'a2', numero: '72', descripcion: 'Alineación indebida', tipoSancion: 'PERDIDA_PUNTOS', sujeto: 'EQUIPO',
    partidosSuspension: null, puntos: 3, esDemo: false }),
  articulo({ id: 'a3', numero: 'DEMO-1', descripcion: 'Baja por riña', tipoSancion: 'BAJA', sujeto: 'CLUB',
    partidosSuspension: null }),
  articulo({ id: 'a4', numero: '99', descripcion: 'Inactivo', activo: false }),
]

function Detalle() {
  const { state } = useLocation() as { state: { mensaje?: string } | null }
  return <p>Detalle: {state?.mensaje}</p>
}

function montar(datos: Expediente = expediente()) {
  get.mockImplementation((ruta: string) => Promise.resolve(ruta === 'articulos' ? catalogo : datos))
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  const router = createMemoryRouter(
    [
      { path: '/app/disciplina/expedientes/:expedienteId/resolucion', element: <PantallaResolverExpediente /> },
      { path: '/app/disciplina/expedientes/:expedienteId', element: <Detalle /> },
    ],
    { initialEntries: ['/app/disciplina/expedientes/x1/resolucion'] },
  )
  return render(
    <QueryClientProvider client={cliente}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.resetAllMocks()
  vi.spyOn(Date, 'now').mockReturnValue(Date.parse('2035-09-10T05:00:00Z'))
  sesion.yo.permisos = permisos('disciplina.expediente:CONSULTAR', 'disciplina.expediente:RESOLVER',
    'disciplina.catalogo:EDITAR')
  // jsdom no implementa <dialog>.showModal().
  HTMLDialogElement.prototype.showModal = vi.fn(function (this: HTMLDialogElement) {
    this.setAttribute('open', '')
  })
  HTMLDialogElement.prototype.close = vi.fn(function (this: HTMLDialogElement) {
    this.removeAttribute('open')
  })
})

afterEach(() => vi.restoreAllMocks())

describe('PantallaResolverExpediente (F-31, H-27.3)', () => {
  it('H-27 criterio 2 · RF-063: vista previa de efectos, confirmación y resolución con la vigencia desde hoy', async () => {
    const usuario = userEvent.setup()
    post.mockResolvedValue(expediente({ estado: 'RESUELTO', acciones: [] }))
    montar()

    expect(await screen.findByRole('heading', { level: 1, name: 'Resolver expediente EXP-2035-0001' })).toBeInTheDocument()
    expect(screen.queryByRole('radio', { name: /Inactivo/ })).not.toBeInTheDocument()
    await usuario.click(screen.getByRole('radio', { name: /Art\. 48/ }))
    await usuario.type(screen.getByLabelText(/Fundamentos y motivación/), FUNDAMENTOS)

    // Un solo jugador involucrado: se preselecciona, con los partidos del artículo y la vigencia desde hoy.
    expect(screen.getByLabelText(/Jugador sancionado/)).toHaveValue('p1')
    expect(screen.getByLabelText(/Partidos de suspensión/)).toHaveValue('3')
    expect(screen.getByLabelText(/Vigente desde/)).toHaveValue('2035-09-09')
    expect(screen.queryByLabelText(/Vigente hasta/)).not.toBeInTheDocument()
    const previa = screen.getByRole('complementary', { name: 'Vista previa de efectos' })
    expect(within(previa).getByText('Suspensión por 3 partidos')).toBeInTheDocument()
    expect(within(previa).getByText('Desde el 9 sep 2035 hasta cumplir 3 partidos')).toBeInTheDocument()
    expect(within(previa).getByText(/No podrá alinearse en ninguna cédula/)).toBeInTheDocument()
    expect(within(previa).getByText('No oficial')).toBeInTheDocument()

    await usuario.click(screen.getByRole('button', { name: 'Revisar y emitir' }))
    const modal = await screen.findByRole('dialog', { name: /Emitir la resolución del expediente EXP-2035-0001/ })
    expect(within(modal).getByText(/no se podrá modificar/)).toBeInTheDocument()
    expect(post).not.toHaveBeenCalled()
    await usuario.click(within(modal).getByRole('button', { name: 'Emitir resolución' }))

    expect(post).toHaveBeenCalledWith('expedientes/x1/resoluciones', {
      articuloId: 'a1', fundamentos: FUNDAMENTOS, sinSancion: false,
      sanciones: [{ personaId: 'p1', partidos: 3, vigenteDesde: '2035-09-09' }],
    })
    expect(await screen.findByText('Detalle: Resolución emitida. El expediente quedó resuelto.')).toBeInTheDocument()
  })

  it('H-27 criterio 5 · VAL-012: sin artículo no se envía y lo explica', async () => {
    const usuario = userEvent.setup()
    montar()

    await usuario.type(await screen.findByLabelText(/Fundamentos y motivación/), FUNDAMENTOS)
    await usuario.click(screen.getByRole('button', { name: 'Revisar y emitir' }))

    expect(await screen.findByText(/Sin artículo, el expediente sigue en revisión/)).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(post).not.toHaveBeenCalled()
  })

  it('RF-058: un artículo para un club no se puede elegir y explica por qué; la pérdida de puntos cambia la tabla', async () => {
    const usuario = userEvent.setup()
    montar()

    const club = await screen.findByRole('radio', { name: /Art\. DEMO-1/ })
    expect(club).toBeDisabled()
    expect(screen.getByText(/Sanciona a un club; desde aquí solo se sanciona a jugadores y equipos/)).toBeInTheDocument()

    await usuario.click(screen.getByRole('radio', { name: /Art\. 72/ }))
    expect(screen.getByLabelText(/Equipo sancionado/)).toHaveValue('e2')
    expect(screen.getByText('Se descontarán 3 puntos en la tabla de posiciones.')).toBeInTheDocument()
  })

  it('sin sanción: no exige artículo y manda la resolución sin sanciones', async () => {
    const usuario = userEvent.setup()
    post.mockResolvedValue(expediente({ estado: 'RESUELTO', acciones: [] }))
    montar()

    await usuario.click(await screen.findByLabelText('Resolver sin sanción'))
    expect(screen.getByRole('radio', { name: /Art\. 48/ })).toBeDisabled()
    await usuario.type(screen.getByLabelText(/Fundamentos y motivación/), 'No se acreditó la conducta.')
    await usuario.click(screen.getByRole('button', { name: 'Revisar y emitir' }))
    await usuario.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Emitir resolución' }))

    expect(post).toHaveBeenCalledWith('expedientes/x1/resoluciones', {
      fundamentos: 'No se acreditó la conducta.', sinSancion: true, sanciones: [],
    })
  })

  it('un error del backend cierra el modal, muestra la causa y marca el campo', async () => {
    const usuario = userEvent.setup()
    post.mockRejectedValue(new ApiError({ title: 'No procesable', status: 422, codigo: 'RF-058',
      detail: 'Solo se sanciona a quien está involucrado en la incidencia del expediente.',
      errores: [{ campo: 'sanciones[0]', mensaje: 'No es un involucrado de la incidencia.' }] }))
    montar()

    await usuario.click(await screen.findByRole('radio', { name: /Art\. 48/ }))
    await usuario.type(screen.getByLabelText(/Fundamentos y motivación/), FUNDAMENTOS)
    await usuario.click(screen.getByRole('button', { name: 'Revisar y emitir' }))
    await usuario.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Emitir resolución' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(screen.getByText('Solo se sanciona a quien está involucrado en la incidencia del expediente.')).toBeInTheDocument()
    expect(screen.getByText('No es un involucrado de la incidencia.')).toBeInTheDocument()
  })

  it('sin respuesta del servidor, el modal sigue abierto para reintentar', async () => {
    const usuario = userEvent.setup()
    post.mockRejectedValue(new TypeError('Failed to fetch'))
    montar()

    await usuario.click(await screen.findByRole('radio', { name: /Art\. 48/ }))
    await usuario.type(screen.getByLabelText(/Fundamentos y motivación/), FUNDAMENTOS)
    await usuario.click(screen.getByRole('button', { name: 'Revisar y emitir' }))
    const modal = await screen.findByRole('dialog')
    await usuario.click(within(modal).getByRole('button', { name: 'Emitir resolución' }))

    expect(await within(modal).findByRole('alert')).toHaveTextContent('Revisa tu conexión')
  })

  it('RF-062: un expediente abierto o ya resuelto no muestra el formulario', async () => {
    montar(expediente({ estado: 'ABIERTO', acciones: ['INICIAR_REVISION'] }))

    expect(await screen.findByText('Inicia la revisión antes de resolver este expediente')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Revisar y emitir' })).not.toBeInTheDocument()
  })

  it('un expediente manual explica que no tiene involucrados que sancionar aquí', async () => {
    montar(expediente({ origen: 'MANUAL', incidencia: null, partido: null, involucrados: [] }))

    expect(await screen.findByRole('heading', { name: 'Hechos' })).toBeInTheDocument()
    expect(screen.getByText(/Ningún artículo puede sancionar a alguien de este expediente/)).toBeInTheDocument()
  })
})

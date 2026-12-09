import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { pagina, permisos, resumen } from '@/features/disciplina/expedientes/datosPruebaExpedientes'
import { PantallaRecursos } from '@/features/disciplina/recursos/PantallaRecursos'
import type { PlazoRecursoExpediente, Recurso } from '@/features/disciplina/recursos/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get, post, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-directiva', nombreMostrado: 'Directiva', correo: null },
      asignaciones: [],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get, post } }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({ useSesionActual: () => sesion }))

/** Datos de ejemplo (no son datos reales de la Liga). */
const resuelto = resumen('x1', { estado: 'RESUELTO' })

function plazo(cambios: Partial<PlazoRecursoExpediente> = {}): PlazoRecursoExpediente {
  return {
    expediente: { id: 'x1', folio: 'EXP-2035-0001' },
    resolucionId: 'r1',
    plazo: { diasHabiles: 3, fechaLimite: '2035-09-12', noOficial: true },
    diasHabilesRestantes: 2,
    vencido: false,
    clubes: [{ id: 'c1', nombre: 'Club Halcones' }],
    ...cambios,
  }
}

function recurso(cambios: Partial<Recurso> = {}): Recurso {
  return {
    id: 'rc1',
    expediente: { id: 'x1', folio: 'EXP-2035-0001' },
    resolucionId: 'r1',
    club: { id: 'c1', nombre: 'Club Halcones' },
    motivo: 'La expulsión no está acreditada en la cédula.',
    estado: 'INTERPUESTO',
    interpuestoEn: '2035-09-10T10:00:00-06:00',
    plazo: { diasHabiles: 3, fechaLimite: '2035-09-12', noOficial: true },
    ...cambios,
  }
}

type Respuestas = { recursos?: Recurso[]; plazo?: PlazoRecursoExpediente | ApiError }

function responder({ recursos = [], plazo: respuestaPlazo = plazo() }: Respuestas) {
  get.mockImplementation((ruta: string) => {
    if (ruta.startsWith('recursos?')) {
      return Promise.resolve(pagina(recursos))
    }
    if (ruta.startsWith('expedientes?')) {
      return Promise.resolve(pagina([resuelto]))
    }
    if (ruta === 'expedientes/x1/plazo-recurso') {
      return respuestaPlazo instanceof ApiError ? Promise.reject(respuestaPlazo) : Promise.resolve(respuestaPlazo)
    }
    return Promise.reject(new Error(`Ruta inesperada: ${ruta}`))
  })
}

function montar() {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const router = createMemoryRouter([{ path: '/app/disciplina/recursos', element: <PantallaRecursos /> }], {
    initialEntries: ['/app/disciplina/recursos'],
  })
  return render(
    <QueryClientProvider client={cliente}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
}

async function elegirExpediente() {
  await userEvent.selectOptions(await screen.findByLabelText('Expediente resuelto'), 'x1')
}

beforeEach(() => {
  vi.resetAllMocks()
  sesion.yo.permisos = permisos('disciplina.expediente:CONSULTAR', 'disciplina.recurso:INTERPONER')
})

describe('PantallaRecursos (B-21.2, UI-017)', () => {
  it('RF-067: al elegir el expediente muestra el plazo restante «No oficial» e interpone con los argumentos', async () => {
    responder({})
    post.mockResolvedValue(recurso())
    montar()

    expect(await screen.findByRole('heading', { level: 1, name: 'Recursos de inconformidad' })).toBeInTheDocument()
    expect(get).toHaveBeenCalledWith('expedientes?estado=RESUELTO&tamano=100')
    await elegirExpediente()

    expect(await screen.findByText('Quedan 2 días hábiles')).toBeInTheDocument()
    expect(screen.getByText('No oficial')).toBeInTheDocument()
    expect(screen.getByText(/miércoles, 12 de septiembre de 2035/)).toBeInTheDocument()
    expect(screen.queryByLabelText(/Club que interpone/)).not.toBeInTheDocument()

    await userEvent.type(screen.getByLabelText(/Argumentos del recurso/), 'La expulsión no está acreditada.')
    await userEvent.click(screen.getByRole('button', { name: 'Interponer recurso' }))

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('expedientes/x1/recursos', { motivo: 'La expulsión no está acreditada.' }),
    )
    expect(await screen.findByRole('status')).toHaveTextContent('Recurso del expediente EXP-2035-0001 interpuesto.')
  })

  it('RF-067: con el plazo vencido explica el bloqueo y no muestra el formulario', async () => {
    responder({ plazo: plazo({ vencido: true, diasHabilesRestantes: 0 }) })
    montar()
    await elegirExpediente()

    const alerta = await screen.findByRole('alert')
    expect(alerta).toHaveTextContent('El plazo para interponer el recurso ya venció')
    expect(alerta).toHaveTextContent('miércoles, 12 de septiembre de 2035')
    expect(screen.queryByLabelText(/Argumentos del recurso/)).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Interponer recurso' })).not.toBeInTheDocument()
  })

  it('RF-067: valida los argumentos y, con varios clubes posibles, pide el club antes de enviar', async () => {
    responder({
      plazo: plazo({ clubes: [{ id: 'c1', nombre: 'Club Halcones' }, { id: 'c2', nombre: 'Club Toros' }] }),
    })
    post.mockResolvedValue(recurso())
    montar()
    await elegirExpediente()

    await userEvent.click(await screen.findByRole('button', { name: 'Interponer recurso' }))
    expect(screen.getByText('Elige el club que interpone el recurso.')).toBeInTheDocument()
    expect(screen.getByText(/al menos 10 caracteres/)).toBeInTheDocument()
    expect(post).not.toHaveBeenCalled()

    await userEvent.selectOptions(screen.getByLabelText(/Club que interpone/), 'c2')
    await userEvent.type(screen.getByLabelText(/Argumentos del recurso/), 'Argumentos suficientes.')
    await userEvent.click(screen.getByRole('button', { name: 'Interponer recurso' }))

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('expedientes/x1/recursos', { motivo: 'Argumentos suficientes.', clubId: 'c2' }),
    )
  })

  it('RF-067: si el backend responde 409 fuera de plazo, muestra su explicación', async () => {
    responder({})
    post.mockRejectedValue(
      new ApiError({ title: 'Conflicto', status: 409, codigo: 'RF-067', detail: 'El plazo para interponer el recurso venció el 2035-09-12.' }),
    )
    montar()
    await elegirExpediente()

    await userEvent.type(await screen.findByLabelText(/Argumentos del recurso/), 'Argumentos suficientes.')
    await userEvent.click(screen.getByRole('button', { name: 'Interponer recurso' }))

    expect(await screen.findByText('El plazo para interponer el recurso venció el 2035-09-12.')).toBeInTheDocument()
  })

  it('UI-017: lista los recursos con su plazo y estado; sin RESOLVER no ofrece resolver', async () => {
    responder({ recursos: [recurso(), recurso({ id: 'rc2', estado: 'RESUELTO', resolucionFinalId: 'r2' })] })
    montar()

    const filas = await screen.findAllByRole('listitem', { name: 'Recurso del expediente EXP-2035-0001' })
    expect(filas).toHaveLength(2)
    expect(within(filas[0]).getByText('En trámite')).toBeInTheDocument()
    expect(within(filas[0]).getByText(/Hasta el miércoles, 12 de septiembre de 2035/)).toBeInTheDocument()
    expect(within(filas[1]).getByText('Resuelto')).toBeInTheDocument()
    expect(within(filas[0]).getByRole('link', { name: 'Ver el expediente EXP-2035-0001' })).toHaveAttribute(
      'href',
      '/app/disciplina/expedientes/x1',
    )
    expect(screen.queryByRole('button', { name: /Resolver el recurso/ })).not.toBeInTheDocument()
  })

  it('RF-067, DEC-31: la Presidencia resuelve el recurso en trámite con sus fundamentos', async () => {
    sesion.yo.permisos = permisos('disciplina.expediente:CONSULTAR', 'disciplina.recurso:RESOLVER')
    responder({ recursos: [recurso()] })
    post.mockResolvedValue(recurso({ estado: 'RESUELTO', resolucionFinalId: 'r2' }))
    montar()

    expect(await screen.findByRole('heading', { name: 'Recursos' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Interponer un recurso' })).not.toBeInTheDocument()

    await userEvent.click(await screen.findByRole('button', { name: 'Resolver el recurso del expediente EXP-2035-0001' }))
    const dialogo = await screen.findByRole('dialog', { hidden: true })
    expect(within(dialogo).getByText('La expulsión no está acreditada en la cédula.')).toBeInTheDocument()

    await userEvent.type(within(dialogo).getByLabelText(/Fundamentos/), 'Se confirma la resolución de primera instancia.')
    await userEvent.click(within(dialogo).getByRole('button', { name: 'Resolver y cerrar', hidden: true }))

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('recursos/rc1/resolucion', {
        fundamentos: 'Se confirma la resolución de primera instancia.',
      }),
    )
    expect(await screen.findByText(/El expediente quedó cerrado/)).toBeInTheDocument()
  })

  it('UI-017: filtra por estado y muestra el vacío del filtro', async () => {
    responder({})
    montar()

    await userEvent.selectOptions(await screen.findByLabelText('Estado'), 'INTERPUESTO')

    await waitFor(() => expect(get).toHaveBeenCalledWith('recursos?estado=INTERPUESTO&pagina=0&tamano=20'))
    expect(await screen.findByText('No hay recursos en trámite')).toBeInTheDocument()
  })

  it('VAL-015: sin consultar expedientes muestra la página sin permiso', async () => {
    sesion.yo.permisos = []
    responder({})
    montar()

    expect(await screen.findByRole('heading', { level: 1 })).not.toHaveTextContent('Recursos de inconformidad')
    expect(get).not.toHaveBeenCalled()
  })
})

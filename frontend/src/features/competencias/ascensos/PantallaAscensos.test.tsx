import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PantallaAscensos } from '@/features/competencias/ascensos/PantallaAscensos'
import type { Movimiento, PropuestaMovimiento } from '@/features/competencias/ascensos/tipos'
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

const GENERAR = 'competencias.propuesta:GENERAR'
const APROBAR = 'competencias.propuesta:APROBAR'
const TEMPORADAS = 'temporadas.temporada:CONSULTAR'
const RUTA = '/app/programacion/ascensos-descensos'
const LISTA = 'temporadas/t-activa/propuestas-movimiento'

const PRIMERA = { id: 'c-1', nombre: 'Primera' }
const SEGUNDA = { id: 'c-2', nombre: 'Segunda' }
const TERCERA = { id: 'c-3', nombre: 'Tercera' }

function permisos(...codigos: string[]): Permiso[] {
  return codigos.map((codigo) => ({ codigo, modulo: 'M-10', ambito: 'LIGA' }) as Permiso)
}

function movimiento(nombre: string, tipo: Movimiento['tipo'], posicionFinal: number, cambios: Partial<Movimiento> = {}) {
  return {
    equipo: { id: `e-${nombre}`, nombre },
    tipo,
    categoriaOrigen: SEGUNDA,
    categoriaDestino: tipo === 'ASCENSO' ? PRIMERA : TERCERA,
    posicionFinal,
    excluido: false,
    motivoExclusion: null,
    ...cambios,
  } satisfies Movimiento
}

function propuesta(cambios: Partial<PropuestaMovimiento> = {}): PropuestaMovimiento {
  return {
    id: 'pm-1',
    temporada: { id: 't-activa', nombre: 'Temporada 2031' },
    estado: 'PROPUESTA',
    reglas: { version: 2, esDemo: true, equiposAscienden: 2, equiposDescienden: 1 },
    generadaPor: { id: 'perfil-programador', nombre: 'Programador de la liga' },
    generadaEn: '2031-12-01T10:00:00-06:00',
    validadaPor: null,
    validadaEn: null,
    observaciones: null,
    movimientos: [
      movimiento('Alfa', 'ASCENSO', 1, { excluido: true, motivoExclusion: 'Tiene adeudos pendientes o vencidos' }),
      movimiento('Beta', 'ASCENSO', 2),
      movimiento('Gamma', 'ASCENSO', 3),
      movimiento('Omega', 'DESCENSO', 6),
    ],
    categoriasOmitidas: [
      {
        categoria: TERCERA,
        codigo: 'RF-070',
        motivo: 'Tercera tiene 2 partidos de la fase regular sin resultado oficial: la propuesta se genera con la tabla final.',
      },
    ],
    ...cambios,
  }
}

let propuestas: PropuestaMovimiento[] = []

function montar() {
  const enrutador = createMemoryRouter([{ path: RUTA, element: <PantallaAscensos /> }], { initialEntries: [RUTA] })
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })}
    >
      <RouterProvider router={enrutador} />
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  get.mockReset()
  post.mockReset()
  propuestas = [propuesta()]
  sesion.yo.perfil.id = 'perfil-presidente'
  sesion.yo.permisos = permisos(APROBAR, TEMPORADAS)
  get.mockImplementation((ruta: string) => {
    if (ruta.startsWith('temporadas?')) {
      return Promise.resolve({
        contenido: [
          { id: 't-cerrada', nombre: 'Temporada 2030', estado: 'CERRADA' },
          { id: 't-activa', nombre: 'Temporada 2031', estado: 'ACTIVA' },
        ],
        pagina: 0,
        tamano: 100,
        totalElementos: 2,
        totalPaginas: 1,
      })
    }
    if (ruta === LISTA) {
      return Promise.resolve(propuestas)
    }
    return Promise.reject(new Error(`Ruta inesperada ${ruta}`))
  })
})

describe('B-04 · Ascensos y descensos', () => {
  it('VAL-015: sin permiso de generar ni de aprobar muestra la página sin permiso', async () => {
    sesion.yo.permisos = permisos(TEMPORADAS)
    montar()

    expect(await screen.findByRole('heading', { name: /no tienes permiso/i })).toBeInTheDocument()
    expect(get).not.toHaveBeenCalled()
  })

  it('RF-071, RF-072, DEC-65: muestra cada equipo con el criterio aplicado y las reglas «No oficial»', async () => {
    montar()

    const bloque = await screen.findByRole('region', { name: 'Segunda' })
    expect(screen.getByText('Pendiente de validar')).toBeInTheDocument()
    expect(screen.getByText(/Suben 2 y bajan 1 por categoría/)).toBeInTheDocument()
    expect(screen.getByText('No oficial')).toBeInTheDocument()

    const filas = within(bloque).getAllByRole('listitem').filter((fila) => fila.parentElement?.tagName === 'OL')
    expect(filas[0]).toHaveTextContent('Alfa')
    expect(filas[0]).toHaveTextContent('No asciende')
    expect(within(filas[0]).getByRole('list')).toHaveTextContent('Tiene adeudos pendientes o vencidos')
    expect(filas[0]).toHaveTextContent('Su lugar lo toma el siguiente elegible')
    expect(filas[1]).toHaveTextContent('Entre los 2 primeros de la tabla final y elegible')
    expect(filas[2]).toHaveTextContent('Es elegible y sube en lugar de un equipo excluido')
    expect(filas[3]).toHaveTextContent('Desciende')
    expect(filas[3]).toHaveTextContent('Entre los 1 últimos de la tabla final')
  })

  it('DEC-316: lista las categorías omitidas con su causa', async () => {
    montar()

    const omitidas = await screen.findByRole('region', { name: 'Una categoría no se calculó' })
    expect(omitidas).toHaveTextContent('Tercera tiene 2 partidos de la fase regular sin resultado oficial')
    expect(omitidas).toHaveTextContent('observa esta propuesta y genera una nueva')
  })

  it('RF-074: el Presidente valida con motivo y la pantalla muestra el resultado', async () => {
    const usuario = userEvent.setup()
    post.mockImplementation(() => {
      propuestas = [
        propuesta({
          estado: 'VALIDADA',
          validadaPor: { id: 'perfil-presidente', nombre: 'Presidente' },
          validadaEn: '2031-12-02T10:00:00-06:00',
          observaciones: 'Coincide con la tabla final',
        }),
      ]
      return Promise.resolve(propuestas[0])
    })
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Validar propuesta' }))
    const dialogo = screen.getByRole('dialog', { name: 'Validar la propuesta' })
    await usuario.type(within(dialogo).getByLabelText(/Motivo/), 'Coincide con la tabla final')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Validar propuesta' }))

    expect(post).toHaveBeenCalledWith('propuestas-movimiento/pm-1/resolucion', {
      decision: 'VALIDADA',
      motivo: 'Coincide con la tabla final',
    })
    expect(await screen.findByRole('status')).toHaveTextContent('Propuesta validada')
    expect(await screen.findByText('Validada')).toBeInTheDocument()
    expect(screen.getByText('Validada por')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Validar propuesta' })).not.toBeInTheDocument()
  })

  it('RN-021: observar exige motivo de 10 caracteres y no llama al API con uno corto', async () => {
    const usuario = userEvent.setup()
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Observar' }))
    const dialogo = screen.getByRole('dialog', { name: 'Observar la propuesta' })
    await usuario.type(within(dialogo).getByLabelText(/Motivo/), 'Corto')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Observar propuesta' }))

    expect(within(dialogo).getByRole('alert')).toHaveTextContent('al menos 10 caracteres')
    expect(post).not.toHaveBeenCalled()
  })

  it('RF-074: muestra en el modal el rechazo del backend', async () => {
    const usuario = userEvent.setup()
    post.mockRejectedValue(
      new ApiError({
        title: 'Conflicto',
        status: 409,
        codigo: 'RF-074',
        detail: 'La propuesta ya está validada: solo una propuesta pendiente se valida u observa.',
      }),
    )
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Observar' }))
    const dialogo = screen.getByRole('dialog', { name: 'Observar la propuesta' })
    await usuario.type(within(dialogo).getByLabelText(/Motivo/), 'Falta revisar el adeudo del primer lugar')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Observar propuesta' }))

    expect(await within(dialogo).findByRole('alert')).toHaveTextContent('La propuesta ya está validada')
  })

  it('RF-074: quien generó la propuesta no ve validar ni observar', async () => {
    sesion.yo.perfil.id = 'perfil-programador'
    sesion.yo.permisos = permisos(GENERAR, APROBAR, TEMPORADAS)
    montar()

    expect(await screen.findByText(/Tú generaste esta propuesta/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Validar propuesta' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /generar/i })).not.toBeInTheDocument()
  })

  it('RF-073: sin propuesta, el Programador la genera', async () => {
    const usuario = userEvent.setup()
    sesion.yo.perfil.id = 'perfil-programador'
    sesion.yo.permisos = permisos(GENERAR, TEMPORADAS)
    propuestas = []
    post.mockImplementation(() => {
      propuestas = [propuesta()]
      return Promise.resolve(propuestas[0])
    })
    montar()

    await screen.findByText('Esta temporada aún no tiene propuesta')
    await usuario.click(screen.getByRole('button', { name: 'Generar propuesta' }))

    expect(post).toHaveBeenCalledWith(LISTA)
    expect(await screen.findByRole('region', { name: 'Segunda' })).toBeInTheDocument()
  })

  it('DEC-313: con la última observada se puede generar otra y se ve el historial', async () => {
    sesion.yo.perfil.id = 'perfil-programador'
    sesion.yo.permisos = permisos(GENERAR, TEMPORADAS)
    propuestas = [
      propuesta({
        estado: 'OBSERVADA',
        validadaPor: { id: 'perfil-presidente', nombre: 'Presidente' },
        validadaEn: '2031-12-02T10:00:00-06:00',
        observaciones: 'Falta revisar el adeudo del primer lugar',
      }),
    ]
    montar()

    expect(await screen.findByRole('button', { name: 'Generar nueva propuesta' })).toBeInTheDocument()
    expect(screen.getByText('Observada por')).toBeInTheDocument()
    expect(screen.getByText('Falta revisar el adeudo del primer lugar')).toBeInTheDocument()
  })

  it('RF-070, DEC-316: si no se calcula ninguna categoría explica cada causa', async () => {
    const usuario = userEvent.setup()
    sesion.yo.perfil.id = 'perfil-programador'
    sesion.yo.permisos = permisos(GENERAR, TEMPORADAS)
    propuestas = []
    post.mockRejectedValue(
      new ApiError({
        title: 'Conflicto',
        status: 409,
        codigo: 'RF-070',
        detail: 'Ninguna categoría se pudo calcular: revisa la causa de cada una en categoriasOmitidas.',
        extensiones: {
          categoriasOmitidas: [
            { categoria: SEGUNDA, codigo: 'RF-070', motivo: 'Segunda tiene 2 grupos.' },
            { categoria: TERCERA, codigo: 'VAL-011', motivo: 'Tercera tiene equipos empatados en la tabla final.' },
          ],
        },
      }),
    )
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Generar propuesta' }))

    const alerta = await screen.findByRole('alert')
    expect(alerta).toHaveTextContent('No se generó la propuesta: ninguna categoría se pudo calcular.')
    expect(alerta).not.toHaveTextContent('categoriasOmitidas')
    const omitidas = screen.getByRole('region', { name: '2 categorías no se calcularon' })
    expect(omitidas).toHaveTextContent('Segunda tiene 2 grupos.')
    expect(omitidas).toHaveTextContent('Tercera tiene equipos empatados')
  })
})

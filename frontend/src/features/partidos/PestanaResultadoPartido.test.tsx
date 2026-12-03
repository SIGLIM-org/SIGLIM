import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Expediente, ExpedienteResumen } from '@/features/disciplina/expedientes/tipos'
import { PantallaDetallePartido } from '@/features/partidos/PantallaDetallePartido'
import type { PartidoDetalle, VersionResultado } from '@/features/partidos/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'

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

const CONSULTAR = 'partidos.partido:CONSULTAR'
const RESOLVER = 'disciplina.expediente:RESOLVER'
const CONSULTAR_EXPEDIENTES = 'disciplina.expediente:CONSULTAR'
const MOTIVO = 'Alineación indebida de Halcones según la resolución'

const PARTIDO: PartidoDetalle = {
  id: 'p1',
  jornada: { id: 'j1', numero: 8, estadoPublicacion: 'PUBLICADO' },
  temporada: { id: 't1', nombre: 'Temporada 2031' },
  categoria: { id: 'c1', nombre: 'Libre' },
  grupo: { id: 'g1', nombre: 'Grupo A' },
  equipoLocal: { id: 'e1', nombre: 'Halcones' },
  equipoVisitante: { id: 'e2', nombre: 'Toros' },
  cancha: { id: 'k1', nombre: 'Morelos 2' },
  inicio: '2031-03-09T10:00:00-06:00',
  finBloque: '2031-03-09T12:00:00-06:00',
  estado: 'FINALIZADO',
  arbitros: [],
  cedula: { id: 'ced1', estado: 'APROBADA' },
  historial: [],
  accionesPermitidas: [],
}

function version(datos: Partial<VersionResultado>): VersionResultado {
  return {
    id: 'v1',
    version: 1,
    vigente: true,
    golesLocal: 2,
    golesVisitante: 1,
    penalesLocal: null,
    penalesVisitante: null,
    porDefault: false,
    origen: 'CEDULA',
    cedulaId: 'ced1',
    resolucion: null,
    motivo: 'Cédula aprobada por el árbitro central',
    registradoEn: '2031-03-09T13:00:00-06:00',
    registradoPor: { id: 'arb1', nombre: 'Roberto Mendoza' },
    ...datos,
  }
}

const ORIGINAL = version({})
/** La original una vez corregida: se conserva, ya no vigente (RN-024). */
const REEMPLAZADA = { ...ORIGINAL, vigente: false }
const CORREGIDA = version({
  id: 'v2',
  version: 2,
  golesLocal: 0,
  golesVisitante: 3,
  porDefault: true,
  origen: 'RESOLUCION',
  cedulaId: null,
  resolucion: { id: 'r1', folio: 'EXP-2031-0004' },
  motivo: MOTIVO,
  registradoEn: '2031-03-12T10:00:00-06:00',
  registradoPor: { id: 'perfil-1', nombre: 'Comisión' },
})

const EXPEDIENTE_RESUMEN: ExpedienteResumen = {
  id: 'x1',
  folio: 'EXP-2031-0004',
  origen: 'INCIDENCIA',
  estado: 'RESUELTO',
  abiertoEn: '2031-03-09T14:00:00-06:00',
  temporada: { id: 't1', nombre: 'Temporada 2031' },
  incidencia: null,
  partido: {
    id: 'p1',
    inicio: '2031-03-09T10:00:00-06:00',
    local: { id: 'e1', nombre: 'Halcones' },
    visitante: { id: 'e2', nombre: 'Toros' },
  },
  involucrados: [],
}

function expediente(sinSancion = false): Expediente {
  return {
    ...EXPEDIENTE_RESUMEN,
    descripcion: null,
    incidencia: null,
    acciones: [],
    resoluciones: [
      {
        id: 'r1',
        instancia: 'PRIMERA',
        articulo: sinSancion ? null : { id: 'art1', numero: 'DEMO-4', descripcion: 'Alineación indebida' },
        fundamentos: 'Jugador sin registro activo',
        sinSancion,
        resueltaEn: '2031-03-11T18:00:00-06:00',
        sanciones: [],
      },
    ],
  }
}

function otorgar(...codigos: string[]) {
  sesion.yo.permisos = codigos.map((codigo) => ({ codigo, modulo: 'M-08', ambito: 'LIGA', clubId: null }))
}

/** Respuestas del API por ruta. */
function responder(versiones: VersionResultado[], detalleExpediente: Expediente = expediente()) {
  get.mockImplementation((ruta: string) => {
    if (ruta === 'partidos/p1') return Promise.resolve(PARTIDO)
    if (ruta === 'partidos/p1/resultados') return Promise.resolve(versiones)
    if (ruta.startsWith('expedientes?')) {
      return Promise.resolve({ contenido: [EXPEDIENTE_RESUMEN], pagina: 0, tamano: 100, totalElementos: 1, totalPaginas: 1 })
    }
    if (ruta === 'expedientes/x1') return Promise.resolve(detalleExpediente)
    return Promise.reject(new Error(`Ruta inesperada: ${ruta}`))
  })
}

async function abrirPestana() {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  const router = createMemoryRouter([{ path: '/app/partidos/:partidoId', element: <PantallaDetallePartido /> }], {
    initialEntries: ['/app/partidos/p1'],
  })
  render(
    <QueryClientProvider client={cliente}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
  const usuario = userEvent.setup()
  await usuario.click(await screen.findByRole('tab', { name: 'Resultado' }))
  return usuario
}

async function abrirCorreccion(usuario: ReturnType<typeof userEvent.setup>) {
  await usuario.click(await screen.findByRole('button', { name: 'Corregir resultado' }))
  const dialogo = await screen.findByRole('dialog', { name: 'Corregir resultado' })
  await within(dialogo).findByText(/Resolución del/)
  return within(dialogo)
}

beforeEach(() => {
  vi.resetAllMocks()
  sesion.yo.permisos = []
})

describe('Pestaña Resultado del partido (F-25, H-28.2)', () => {
  it('RF-052 · RN-024: muestra la versión vigente corregida y conserva la anterior como reemplazada', async () => {
    otorgar(CONSULTAR)
    responder([CORREGIDA, REEMPLAZADA])
    await abrirPestana()

    const vigente = await screen.findByRole('region', { name: 'Resultado oficial' })
    expect(get).toHaveBeenCalledWith('partidos/p1/resultados')
    expect(within(vigente).getByText('Vigente · versión 2')).toBeInTheDocument()
    expect(within(vigente).getByText('Corregido por resolución')).toBeInTheDocument()
    expect(within(vigente).getByText('Por default')).toBeInTheDocument()
    expect(within(vigente).getByText('Halcones 0, Toros 3')).toBeInTheDocument()
    expect(within(vigente).getByText('Resolución del expediente EXP-2031-0004')).toBeInTheDocument()
    expect(within(vigente).getByText(MOTIVO)).toBeInTheDocument()

    const anteriores = screen.getByRole('region', { name: /Versiones anteriores/ })
    const fila = within(anteriores).getByRole('listitem')
    expect(within(fila).getByText('Versión 1')).toBeInTheDocument()
    expect(within(fila).getByText('Reemplazada')).toBeInTheDocument()
    expect(within(fila).getByText('2 – 1')).toBeInTheDocument()
    expect(within(fila).getByText('Cédula aprobada por el árbitro')).toBeInTheDocument()
    expect(within(fila).getByText(/Roberto Mendoza/)).toBeInTheDocument()
  })

  it('RF-052: las versiones se piden solo al abrir la pestaña', async () => {
    otorgar(CONSULTAR)
    responder([ORIGINAL])
    const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const router = createMemoryRouter([{ path: '/app/partidos/:partidoId', element: <PantallaDetallePartido /> }], {
      initialEntries: ['/app/partidos/p1'],
    })
    render(
      <QueryClientProvider client={cliente}>
        <RouterProvider router={router} />
      </QueryClientProvider>,
    )

    await screen.findByRole('heading', { level: 1, name: 'Halcones vs. Toros' })
    expect(get).not.toHaveBeenCalledWith('partidos/p1/resultados')
  })

  it('RF-048: sin resultado oficial explica cuándo se oficializa y no ofrece corregir', async () => {
    otorgar(CONSULTAR, RESOLVER, CONSULTAR_EXPEDIENTES)
    responder([])
    await abrirPestana()

    expect(await screen.findByText('Todavía no hay resultado oficial')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Corregir resultado' })).not.toBeInTheDocument()
  })

  it('DEC-290: sin disciplina.expediente:RESOLVER no aparece «Corregir resultado»', async () => {
    otorgar(CONSULTAR)
    responder([ORIGINAL])
    await abrirPestana()

    expect(await screen.findByText('Vigente · versión 1')).toBeInTheDocument()
    expect(screen.queryByText('Corregido por resolución')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Corregir resultado' })).not.toBeInTheDocument()
  })

  it('RF-052: la Comisión corrige con la resolución del expediente del partido y ve la versión nueva', async () => {
    otorgar(CONSULTAR, RESOLVER, CONSULTAR_EXPEDIENTES)
    responder([ORIGINAL])
    post.mockResolvedValue([CORREGIDA, REEMPLAZADA])
    const usuario = await abrirPestana()
    const dialogo = await abrirCorreccion(usuario)

    expect(get).toHaveBeenCalledWith('expedientes?estado=RESUELTO&temporadaId=t1&pagina=0&tamano=100')
    expect(dialogo.getByLabelText(/Expediente que ordena la corrección/)).toHaveValue('x1')
    expect(dialogo.getByText(/Art\. DEMO-4/)).toBeInTheDocument()
    await usuario.clear(dialogo.getByLabelText(/Goles de Halcones/))
    await usuario.type(dialogo.getByLabelText(/Goles de Halcones/), '0')
    await usuario.clear(dialogo.getByLabelText(/Goles de Toros/))
    await usuario.type(dialogo.getByLabelText(/Goles de Toros/), '3')
    await usuario.click(dialogo.getByLabelText('Partido perdido por default'))
    await usuario.type(dialogo.getByLabelText(/Motivo/), MOTIVO)
    await usuario.click(dialogo.getByRole('button', { name: 'Corregir resultado' }))

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('partidos/p1/resultados', {
        resolucionId: 'r1',
        golesLocal: 0,
        golesVisitante: 3,
        porDefault: true,
        motivo: MOTIVO,
      }),
    )
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(await screen.findByText('Vigente · versión 2')).toBeInTheDocument()
    expect(screen.getByText('Reemplazada')).toBeInTheDocument()
  })

  it('VAL-010: el rechazo del backend se muestra en el campo del expediente', async () => {
    otorgar(CONSULTAR, RESOLVER, CONSULTAR_EXPEDIENTES)
    responder([ORIGINAL])
    post.mockRejectedValue(
      new ApiError({
        status: 403,
        title: 'Prohibido',
        codigo: 'VAL-010',
        detail: 'La resolución del expediente EXP-2031-0004 es de otra temporada: solo corrige partidos de su temporada.',
      }),
    )
    const usuario = await abrirPestana()
    const dialogo = await abrirCorreccion(usuario)

    await usuario.clear(dialogo.getByLabelText(/Goles de Halcones/))
    await usuario.type(dialogo.getByLabelText(/Goles de Halcones/), '0')
    await usuario.type(dialogo.getByLabelText(/Motivo/), MOTIVO)
    await usuario.click(dialogo.getByRole('button', { name: 'Corregir resultado' }))

    expect(await dialogo.findByText(/es de otra temporada/)).toBeInTheDocument()
    expect(dialogo.getByLabelText(/Expediente que ordena la corrección/)).toHaveAttribute('aria-invalid', 'true')
  })

  it('VAL-010: una resolución sin sanción se avisa y no se envía', async () => {
    otorgar(CONSULTAR, RESOLVER, CONSULTAR_EXPEDIENTES)
    responder([ORIGINAL], expediente(true))
    const usuario = await abrirPestana()
    const dialogo = await abrirCorreccion(usuario)

    expect(dialogo.getByText('Se dictó sin sanción: no puede corregir un resultado.')).toBeInTheDocument()
    await usuario.type(dialogo.getByLabelText(/Motivo/), MOTIVO)
    await usuario.click(dialogo.getByRole('button', { name: 'Corregir resultado' }))

    expect(
      await dialogo.findByText('Esta resolución se dictó sin sanción: no ordena corregir un resultado.'),
    ).toBeInTheDocument()
    expect(post).not.toHaveBeenCalled()
  })

  it('RF-047: los penales solo se piden con empate y se envían los dos', async () => {
    otorgar(CONSULTAR, RESOLVER, CONSULTAR_EXPEDIENTES)
    responder([ORIGINAL])
    post.mockResolvedValue([CORREGIDA, REEMPLAZADA])
    const usuario = await abrirPestana()
    const dialogo = await abrirCorreccion(usuario)

    expect(dialogo.queryByLabelText(/Penales de Halcones/)).not.toBeInTheDocument()
    await usuario.clear(dialogo.getByLabelText(/Goles de Halcones/))
    await usuario.type(dialogo.getByLabelText(/Goles de Halcones/), '1')
    await usuario.type(dialogo.getByLabelText(/Penales de Halcones/), '4')
    await usuario.click(dialogo.getByRole('button', { name: 'Corregir resultado' }))
    expect(await dialogo.findByText(/Escribe los penales de los dos equipos/)).toBeInTheDocument()

    await usuario.type(dialogo.getByLabelText(/Penales de Toros/), '3')
    await usuario.type(dialogo.getByLabelText(/Motivo/), MOTIVO)
    await usuario.click(dialogo.getByRole('button', { name: 'Corregir resultado' }))

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith(
        'partidos/p1/resultados',
        expect.objectContaining({ golesLocal: 1, golesVisitante: 1, penalesLocal: 4, penalesVisitante: 3 }),
      ),
    )
  })

  it('RF-080: si la corrección cambia al ganador de una llave ya avanzada, el aviso del backend se muestra y el modal sigue abierto', async () => {
    otorgar(CONSULTAR, RESOLVER, CONSULTAR_EXPEDIENTES)
    responder([ORIGINAL])
    post.mockRejectedValue(
      new ApiError({
        status: 409,
        title: 'Conflicto',
        codigo: 'RF-080',
        detail: 'La corrección cambia al ganador de la llave y la siguiente ronda ya tiene partido.',
      }),
    )
    const usuario = await abrirPestana()
    const dialogo = await abrirCorreccion(usuario)

    await usuario.clear(dialogo.getByLabelText(/Goles de Halcones/))
    await usuario.type(dialogo.getByLabelText(/Goles de Halcones/), '0')
    await usuario.type(dialogo.getByLabelText(/Motivo/), MOTIVO)
    await usuario.click(dialogo.getByRole('button', { name: 'Corregir resultado' }))

    expect(await dialogo.findByRole('alert')).toHaveTextContent('la siguiente ronda ya tiene partido')
    expect(screen.getByRole('dialog', { name: 'Corregir resultado' })).toBeInTheDocument()
  })
})

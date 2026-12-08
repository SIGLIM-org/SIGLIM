import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { partidosPorJugar } from '@/features/inicio/ProximosPartidos'
import type { PartidoPublico } from '@/features/portal/tipos'
import type { Asignacion, Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'
import { PanelInicio, saludo } from '@/pages/PanelInicio'

const { get, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-1', nombreMostrado: 'Ramón Medina', correo: null },
      asignaciones: [] as Asignacion[],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get, post: vi.fn() } }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({
  useSesionActual: () => sesion,
}))

function permiso(
  codigo: string,
  ambito: Permiso['ambito'] = 'LIGA',
  clubId: string | null = null,
): Permiso {
  return { codigo, modulo: 'M-00', ambito, clubId }
}

function pagina<T>(contenido: T[], totalElementos = contenido.length) {
  return { contenido, pagina: 0, tamano: 1, totalElementos, totalPaginas: 1 }
}

const SIN_AVISOS = pagina([])

/** Respuestas por prefijo de ruta; una ruta no simulada falla la prueba. */
function simular(respuestas: Record<string, unknown>) {
  get.mockImplementation(async (ruta: string) => {
    const clave = Object.keys(respuestas)
      .sort((a, b) => b.length - a.length)
      .find((prefijo) => ruta.startsWith(prefijo))
    if (clave === undefined) {
      throw new Error(`Ruta no simulada: ${ruta}`)
    }
    const respuesta = respuestas[clave]
    if (respuesta instanceof Error) {
      throw respuesta
    }
    return respuesta
  })
}

function montar() {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })

  return render(
    <QueryClientProvider client={cliente}>
      <MemoryRouter>
        <PanelInicio />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

function partido(id: string, inicio: string, local = 'eq-1', visitante = 'eq-2'): PartidoPublico {
  return {
    id,
    inicio,
    estado: 'PROGRAMADO',
    categoria: { id: 'cat-1', nombre: 'Libre' },
    grupo: { id: 'g-1', nombre: 'Grupo A' },
    jornada: { numero: 8, faseFinal: false },
    equipoLocal: { id: local, nombre: `Equipo ${local}` },
    equipoVisitante: { id: visitante, nombre: `Equipo ${visitante}` },
    cancha: { nombre: 'Cancha 2' },
  }
}

beforeEach(() => {
  get.mockReset()
  sesion.yo.asignaciones = []
  sesion.yo.permisos = []
})

describe('PanelInicio (UI-002)', () => {
  it('F-07: el Presidente ve sus pendientes con número y enlace a cada trámite', async () => {
    sesion.yo.permisos = [
      permiso('programacion.jornada:APROBAR'),
      permiso('organizacion.afiliacion:APROBAR'),
      permiso('seguridad.permisos:APROBAR_INCOMPATIBLE'),
      permiso('disciplina.recurso:RESOLVER'),
      permiso('disciplina.expediente:CONSULTAR'),
    ]
    simular({
      'publicaciones/pendientes': pagina([], 2),
      'afiliaciones?estado=SOLICITADA': pagina([], 5),
      'solicitudes-cambio-permisos': pagina([], 0),
      'expedientes?estado=EN_RECURSO': new ApiError({
        title: 'Error',
        status: 500,
        detail: 'Falla del servidor',
        codigo: 'ERROR_INTERNO',
      }),
    })

    montar()

    const pendientes = screen.getByRole('region', { name: 'Por atender' })
    const jornadas = await within(pendientes).findByRole('link', {
      name: /Publicaciones por aprobar/,
    })
    expect(jornadas).toHaveAttribute('href', '/app/programacion/jornadas')
    expect(within(jornadas).getByText('2')).toBeInTheDocument()
    expect(
      await within(pendientes).findByRole('link', { name: /Afiliaciones por aprobar/ }),
    ).toHaveAttribute('href', '/app/organizacion/afiliaciones')

    // Con cero no hay a dónde ir; lo dice con ícono y texto (RNF-008).
    expect(await within(pendientes).findByText('Sin pendientes')).toBeInTheDocument()
    expect(
      within(pendientes).queryByRole('link', { name: /Cambios de permisos/ }),
    ).not.toBeInTheDocument()

    // Una consulta que falla no tumba el resto del panel.
    expect(await within(pendientes).findByText('No se pudo consultar.')).toBeInTheDocument()
    expect(within(pendientes).getByRole('button', { name: 'Reintentar' })).toBeInTheDocument()
    expect(get).toHaveBeenCalledWith('afiliaciones?estado=SOLICITADA&pagina=0&tamano=1')
  })

  it('F-08: la Directiva ve su club, sus jugadores y «Registrar jugador», sin bandejas de liga', async () => {
    sesion.yo.asignaciones = [
      {
        id: 'a-1',
        rol: { codigo: 'DIRECTIVA_CLUB', nombre: 'Directiva de club' },
        ambito: 'CLUB',
        club: { id: 'c-1', nombre: 'Halcones FC' },
      },
    ]
    sesion.yo.permisos = [
      permiso('registros.registro:CONSULTAR', 'CLUB', 'c-1'),
      permiso('registros.registro:EDITAR', 'CLUB', 'c-1'),
      permiso('organizacion.afiliacion:CAPTURAR', 'CLUB', 'c-1'),
    ]
    simular({
      'afiliaciones?': pagina([
        {
          id: 'af-1',
          folio: 'AF-2026-0137',
          club: { id: 'c-1', nombre: 'Halcones FC' },
          temporada: { id: 't-1', nombre: '2026–2027', estado: 'ACTIVA' },
          estado: 'APROBADA',
        },
      ]),
      'registros-jugador?clubId=c-1&estado=ACTIVO': pagina([], 64),
      'registros-jugador?clubId=c-1&estado=PENDIENTE_VALIDACION': pagina([], 3),
      'registros-jugador?clubId=c-1&estado=RECHAZADO': pagina([], 1),
    })

    montar()

    const club = screen.getByRole('region', { name: 'Resumen de Halcones FC' })
    expect(within(club).getByRole('heading', { name: 'Halcones FC' })).toBeInTheDocument()
    expect(await within(club).findByText('AF-2026-0137')).toBeInTheDocument()
    expect(within(club).getByText(/Afiliación 2026–2027 · Aprobada/)).toBeInTheDocument()
    expect(await within(club).findByText('64')).toBeInTheDocument()
    expect(await within(club).findByText('3')).toBeInTheDocument()
    expect(within(club).getByRole('link', { name: 'Registrar jugador' })).toHaveAttribute(
      'href',
      '/app/organizacion/jugadores/alta',
    )
    expect(screen.queryByRole('region', { name: 'Por atender' })).not.toBeInTheDocument()
  })

  it('DEC-212: el Árbitro ve sus cédulas por validar y sus próximas designaciones', async () => {
    sesion.yo.permisos = [
      permiso('partidos.cedula:APROBAR', 'PROPIO'),
      permiso('partidos.cedula:CONSULTAR', 'PROPIO'),
      permiso('arbitraje.designacion:CONSULTAR', 'PROPIO'),
      permiso('notificaciones.aviso:CONSULTAR', 'PROPIO'),
    ]
    simular({
      'cedulas?estado=PENDIENTE_VALIDACION': pagina([], 1),
      'mis-designaciones?': pagina([
        {
          designacionId: 'd-1',
          funcion: 'CENTRAL',
          partido: {
            id: 'p-1',
            inicio: '2026-12-12T10:00:00-06:00',
            finBloque: '2026-12-12T12:00:00-06:00',
            estado: 'PROGRAMADO',
            cancha: { id: 'ca-1', nombre: 'Cancha 4' },
            equipoLocal: { id: 'e-1', nombre: 'Toros' },
            equipoVisitante: { id: 'e-2', nombre: 'Leones' },
            categoria: { id: 'cat-1', nombre: 'Libre' },
            grupo: { id: 'g-1', nombre: 'A' },
            jornada: { id: 'j-1', numero: 9 },
          },
          cedula: null,
        },
      ]),
      notificaciones: SIN_AVISOS,
    })

    montar()

    expect(
      await screen.findByRole('link', { name: /Cédulas por validar/ }),
    ).toHaveAttribute('href', '/app/cedulas')
    const designaciones = screen.getByRole('region', { name: 'Mis próximas designaciones' })
    expect(await within(designaciones).findByText('Toros vs Leones')).toBeInTheDocument()
    expect(within(designaciones).getByRole('link', { name: 'Ver todas' })).toHaveAttribute(
      'href',
      '/app/mis-designaciones',
    )
    expect(await screen.findByText(/Sin notificaciones/)).toBeInTheDocument()
  })

  it('F-35: el jugador ve su próximo partido y sus sanciones vigentes', async () => {
    sesion.yo.permisos = [permiso('registros.registro:CONSULTAR', 'PROPIO')]
    simular({
      'mi-informacion/per-1': {
        persona: { id: 'per-1', nombreCompleto: 'Diego Salas', curpEnmascarada: 'SA**', esMenor: false },
        registros: [
          {
            proximosPartidos: [
              {
                id: 'p-1',
                jornada: 9,
                inicio: '2026-12-13T09:00:00-06:00',
                cancha: 'Cancha 1',
                local: { id: 'e-1', nombre: 'Halcones' },
                visitante: { id: 'e-2', nombre: 'Pumas' },
                esLocal: true,
                estado: 'PROGRAMADO',
                resultado: null,
              },
            ],
          },
        ],
        sanciones: [{ id: 's-1', estado: 'VIGENTE' }],
      },
      'mi-informacion': {
        titulares: [{ personaId: 'per-1', nombre: 'Diego Salas', esPropia: true, esMenor: false }],
      },
    })

    montar()

    const informacion = screen.getByRole('region', { name: 'Mi información' })
    expect(await within(informacion).findByText('Halcones vs Pumas')).toBeInTheDocument()
    expect(within(informacion).getByText('1 sanción vigente')).toBeInTheDocument()
    expect(within(informacion).getByRole('link', { name: 'Ver detalle' })).toHaveAttribute(
      'href',
      '/app/mi-informacion?persona=per-1',
    )
  })

  it('el Administrador sin pendientes ve accesos a sus pantallas y no un panel vacío', () => {
    sesion.yo.permisos = [
      { ...permiso('seguridad.usuario:CONSULTAR'), modulo: 'M-01' },
      { ...permiso('auditoria.registro:CONSULTAR'), modulo: 'M-01' },
    ]
    simular({})

    montar()

    const accesos = screen.getByRole('region', { name: 'Accesos rápidos' })
    expect(within(accesos).getByRole('link', { name: /Usuarios/ })).toHaveAttribute(
      'href',
      '/app/administracion/usuarios',
    )
    expect(within(accesos).getByRole('link', { name: /Auditoría/ })).toBeInTheDocument()
    expect(within(accesos).queryByRole('link', { name: /Roles y permisos/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Por atender' })).not.toBeInTheDocument()
    expect(get).not.toHaveBeenCalled()
  })
})

describe('utilidades de Inicio', () => {
  it('partidosPorJugar descarta los ya iniciados, filtra por equipo y ordena por inicio', () => {
    const ahora = new Date('2026-12-12T09:00:00-06:00').getTime()
    const partidos = [
      partido('tarde', '2026-12-13T16:00:00-06:00'),
      partido('pasado', '2026-12-12T08:00:00-06:00'),
      partido('ajeno', '2026-12-12T10:00:00-06:00', 'eq-8', 'eq-9'),
      partido('temprano', '2026-12-12T11:00:00-06:00', 'eq-3', 'eq-1'),
    ]

    expect(partidosPorJugar(partidos, ahora).map(({ id }) => id)).toEqual([
      'ajeno',
      'temprano',
      'tarde',
    ])
    expect(partidosPorJugar(partidos, ahora, ['eq-1']).map(({ id }) => id)).toEqual([
      'temprano',
      'tarde',
    ])
  })

  it('saluda según la hora de la Liga (America/Mexico_City)', () => {
    expect(saludo(new Date('2026-12-08T09:00:00-06:00'))).toBe('Buenos días')
    expect(saludo(new Date('2026-12-08T15:00:00-06:00'))).toBe('Buenas tardes')
    expect(saludo(new Date('2026-12-08T21:00:00-06:00'))).toBe('Buenas noches')
  })
})

import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { rutas } from '@/app/router'

const { obtenerSesion, alCambiarSesion, obtenerYo, obtenerCatalogo } =
  vi.hoisted(() => ({
    obtenerSesion: vi.fn(),
    alCambiarSesion: vi.fn(),
    obtenerYo: vi.fn(),
    obtenerCatalogo: vi.fn(),
  }))

vi.mock('@/lib/supabase', () => ({
  supabase: {
    auth: {
      getSession: obtenerSesion,
      onAuthStateChange: alCambiarSesion,
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({
  api: {
    get: (ruta: string) => (ruta === '/yo' ? obtenerYo() : obtenerCatalogo(ruta)),
  },
}))

function montar(ruta: string) {
  const clienteConsultas = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  const enrutador = createMemoryRouter(rutas, { initialEntries: [ruta] })

  render(
    <QueryClientProvider client={clienteConsultas}>
      <RouterProvider router={enrutador} />
    </QueryClientProvider>,
  )
}

function permiso(codigo: string, modulo: string) {
  return { codigo, modulo, ambito: 'LIGA' as const, clubId: null }
}

const yoCapturista = {
  perfil: {
    id: 'perfil-capturista',
    nombreMostrado: 'Leonardo López',
    correo: null,
  },
  asignaciones: [],
  permisos: [permiso('partidos.partido:CONSULTAR', 'M-08')],
}

function iniciarSesion() {
  obtenerSesion.mockResolvedValue({
    data: { session: { access_token: 'token-de-prueba' } },
    error: null,
  })
  obtenerYo.mockResolvedValue(yoCapturista)
}

describe('router', () => {
  beforeEach(() => {
    obtenerSesion.mockReset()
    alCambiarSesion.mockReset()
    alCambiarSesion.mockReturnValue({
      data: { subscription: { unsubscribe: vi.fn() } },
    })
    obtenerYo.mockReset()
    obtenerCatalogo.mockReset()
    obtenerCatalogo.mockResolvedValue([])
    obtenerSesion.mockResolvedValue({ data: { session: null }, error: null })
    obtenerYo.mockResolvedValue({
      perfil: {
        id: 'perfil-1',
        nombreMostrado: 'Ana Pérez',
        correo: null,
      },
      asignaciones: [],
      permisos: [],
    })
  })

  it('muestra el portal público en /', () => {
    montar('/')

    expect(
      screen.getByRole('heading', { name: 'Programación de la semana' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('link', { name: 'SIGLIM, portal público' }),
    ).toBeInTheDocument()
  })

  it('muestra los resultados del portal en /resultados', () => {
    montar('/resultados')

    expect(
      screen.getByRole('heading', { name: 'Resultados oficiales' }),
    ).toBeInTheDocument()
  })

  it('muestra la tabla de posiciones del portal en /tabla', () => {
    montar('/tabla')

    expect(
      screen.getByRole('heading', { name: 'Tabla de posiciones' }),
    ).toBeInTheDocument()
  })

  it('muestra el aviso de privacidad en /aviso-de-privacidad', () => {
    montar('/aviso-de-privacidad')

    expect(
      screen.getByRole('heading', { name: 'Aviso de privacidad' }),
    ).toBeInTheDocument()
  })

  it('H-07.2: la sección Programación enlaza a Canchas solo con su permiso', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('canchas.cancha:CONSULTAR', 'M-06')],
    })

    montar('/app/programacion')

    expect(await screen.findByRole('link', { name: /Canchas/ })).toHaveAttribute(
      'href',
      '/app/programacion/canchas',
    )
  })

  it('H-07.2: con otro permiso del módulo no enlaza a Canchas y su URL responde 403', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('programacion.jornada:CONSULTAR', 'M-07')],
    })

    montar('/app/programacion/canchas')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Canchas/ })).not.toBeInTheDocument()
  })

  it('H-06.2: con organizacion.club:CONSULTAR, la URL de Clubes muestra la pantalla', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('organizacion.club:CONSULTAR', 'M-03')],
    })
    obtenerCatalogo.mockImplementation(async (ruta: string) =>
      ruta.startsWith('clubes?')
        ? { contenido: [], pagina: 0, tamano: 20, totalElementos: 0, totalPaginas: 0 }
        : [],
    )

    montar('/app/organizacion/clubes')

    expect(await screen.findByRole('heading', { name: 'Clubes' })).toBeInTheDocument()
    expect(await screen.findByText('Aún no hay clubes registrados')).toBeInTheDocument()
  })

  it('H-06.2: la sección Organización enlaza a Clubes con su permiso', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('organizacion.club:CONSULTAR', 'M-03')],
    })

    montar('/app/organizacion')

    expect(await screen.findByRole('link', { name: /Clubes/ })).toHaveAttribute(
      'href',
      '/app/organizacion/clubes',
    )
  })

  it('H-09.4 · DEC-116: la sección Organización enlaza a Jugadores con los tres permisos', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [
        permiso('registros.registro:CONSULTAR', 'M-04'),
        permiso('organizacion.equipo:CONSULTAR', 'M-03'),
        permiso('organizacion.club:CONSULTAR', 'M-03'),
      ],
    })

    montar('/app/organizacion')

    expect(await screen.findByRole('link', { name: /^Jugadores/ })).toHaveAttribute(
      'href',
      '/app/organizacion/jugadores',
    )
  })

  it('H-09.4 · DEC-116: con solo registros.registro:CONSULTAR no enlaza a Jugadores', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('registros.registro:CONSULTAR', 'M-04')],
    })

    montar('/app/organizacion')

    expect(await screen.findByRole('heading', { name: 'Organización' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /^Jugadores/ })).not.toBeInTheDocument()
  })

  it('H-09.3: sin registros.registro:EDITAR, la URL del alta muestra la 403', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('registros.registro:CONSULTAR', 'M-04')],
    })

    montar('/app/organizacion/jugadores/alta')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
  })

  it('H-09.3: con registros.registro:EDITAR, la URL del alta muestra el asistente', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('registros.registro:EDITAR', 'M-04')],
    })
    obtenerCatalogo.mockImplementation(async (ruta: string) =>
      ruta.startsWith('equipos?')
        ? { contenido: [], pagina: 0, tamano: 100, totalElementos: 0, totalPaginas: 0 }
        : [],
    )

    montar('/app/organizacion/jugadores/alta')

    expect(await screen.findByRole('heading', { name: 'Alta de jugador' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Identidad del jugador' })).toBeInTheDocument()
  })

  it('H-10.3: la sección Organización enlaza a Validación de registros solo con registros.registro:VALIDAR', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [
        permiso('registros.registro:VALIDAR', 'M-04'),
        permiso('registros.registro:CONSULTAR', 'M-04'),
      ],
    })

    montar('/app/organizacion')

    expect(await screen.findByRole('link', { name: /Validación de registros/ })).toHaveAttribute(
      'href',
      '/app/organizacion/registros',
    )
  })

  it('H-10.3: con registros.registro:CONSULTAR (Comisión) no enlaza a la bandeja y su URL responde 403', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('registros.registro:CONSULTAR', 'M-04')],
    })

    montar('/app/organizacion/registros')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
  })

  it('H-10.3: sin registros.documento:CREAR, la URL de los documentos muestra la 403', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('registros.registro:CONSULTAR', 'M-04')],
    })

    montar('/app/organizacion/jugadores/reg-1/documentos')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
  })

  it('H-21.2: la sección Administración enlaza a Auditoría solo con su permiso', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('auditoria.registro:CONSULTAR', 'M-01')],
    })

    montar('/app/administracion')

    expect(await screen.findByRole('link', { name: /Auditoría/ })).toHaveAttribute(
      'href',
      '/app/administracion/auditoria',
    )
  })

  it('H-21.2: con otro permiso del módulo no enlaza a Auditoría y su URL responde 403', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('seguridad.rol:CONSULTAR', 'M-01')],
    })

    montar('/app/administracion/auditoria')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Auditoría/ })).not.toBeInTheDocument()
  })

  it('H-03.2: la sección Administración enlaza a Usuarios solo con su permiso', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('seguridad.usuario:CONSULTAR', 'M-01')],
    })

    montar('/app/administracion')

    expect(await screen.findByRole('link', { name: /Usuarios/ })).toHaveAttribute(
      'href',
      '/app/administracion/usuarios',
    )
  })

  it('H-03.2: con otro permiso del módulo no enlaza a Usuarios y su URL responde 403', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('seguridad.rol:CONSULTAR', 'M-01')],
    })

    montar('/app/administracion/usuarios')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Usuarios/ })).not.toBeInTheDocument()
  })

  it('H-03.2: con permiso, la URL de Usuarios muestra la pantalla', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('seguridad.usuario:CONSULTAR', 'M-01')],
    })
    obtenerCatalogo.mockImplementation(async (ruta: string) => {
      if (ruta.startsWith('usuarios?')) {
        return { contenido: [], pagina: 0, tamano: 20, totalElementos: 0, totalPaginas: 0 }
      }
      if (ruta.startsWith('clubes?')) {
        return { contenido: [], pagina: 0, tamano: 100, totalElementos: 0, totalPaginas: 0 }
      }
      return []
    })

    montar('/app/administracion/usuarios')

    expect(await screen.findByRole('heading', { name: 'Usuarios' })).toBeInTheDocument()
    expect(await screen.findByText('Aún no hay cuentas registradas')).toBeInTheDocument()
  })

  it('B-27.2: la sección Administración enlaza a Comunicados con permiso de aprobar', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('publicacion.comunicado:APROBAR', 'M-11')],
    })

    montar('/app/administracion')

    expect(await screen.findByRole('link', { name: /Comunicados/ })).toHaveAttribute(
      'href',
      '/app/administracion/comunicados',
    )
  })

  it('B-27.2: con otro permiso del módulo no enlaza a Comunicados y su URL responde 403', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('seguridad.rol:CONSULTAR', 'M-01')],
    })

    montar('/app/administracion/comunicados')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Comunicados/ })).not.toBeInTheDocument()
  })

  it('H-26.2: la sección Disciplina enlaza a Catálogos solo con su permiso', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('disciplina.catalogo:EDITAR', 'M-09')],
    })

    montar('/app/disciplina')

    expect(await screen.findByRole('link', { name: /Catálogos/ })).toHaveAttribute(
      'href',
      '/app/disciplina/catalogos',
    )
  })

  it('H-26.2: con otro permiso del módulo no enlaza a Catálogos', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('disciplina.expediente:CONSULTAR', 'M-09')],
    })

    montar('/app/disciplina')

    expect(
      await screen.findByRole('heading', { name: 'Disciplina' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Catálogos/ })).not.toBeInTheDocument()
  })

  it('H-26.2: con permiso, la URL de Catálogos muestra la pantalla', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('disciplina.catalogo:EDITAR', 'M-09')],
    })

    montar('/app/disciplina/catalogos')

    expect(
      await screen.findByRole('heading', { name: 'Catálogos disciplinarios' }),
    ).toBeInTheDocument()
  })

  it('H-26.2: sin el permiso de catálogos, su URL responde 403', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('disciplina.expediente:CONSULTAR', 'M-09')],
    })

    montar('/app/disciplina/catalogos')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
  })

  it('muestra la página 404 en una ruta inexistente', () => {
    montar('/ruta-que-no-existe')

    expect(
      screen.getByRole('heading', { name: 'No encontramos lo que buscas' }),
    ).toBeInTheDocument()
  })

  it('envía /app al inicio de sesión cuando no hay sesión', async () => {
    montar('/app')

    expect(
      await screen.findByRole('heading', { name: 'Iniciar sesión' }),
    ).toBeInTheDocument()
  })

  it('muestra la aplicación interna en /app cuando hay sesión', async () => {
    obtenerSesion.mockResolvedValue({
      data: { session: { access_token: 'token-de-prueba' } },
      error: null,
    })

    montar('/app')

    // UI-002: Inicio saluda a la persona de la sesión (F-07).
    expect(
      await screen.findByRole('heading', { level: 1, name: /Ana Pérez/ }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('navigation', { name: 'Menú Ejecutivo' }),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('heading', { name: 'Tesorería y cuotas' }),
    ).not.toBeInTheDocument()
  })

  it('H-29.2: /app muestra la tarjeta de adeudos con tesoreria.cobro:CONSULTAR', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('tesoreria.cobro:CONSULTAR', 'M-13')],
    })
    obtenerCatalogo.mockImplementation(async (ruta: string) => {
      if (ruta === 'adeudos') {
        return {
          total: 1500,
          pendiente: 1500,
          vencido: 0,
          cobros: 1,
          clubes: [
            {
              club: { id: 'c-1', nombre: 'Club Halcones' },
              total: 1500,
              pendiente: 1500,
              vencido: 0,
              cobros: 1,
              equipos: [],
            },
          ],
        }
      }
      return []
    })

    montar('/app')

    expect(
      await screen.findByRole('heading', { name: 'Tesorería y cuotas' }),
    ).toBeInTheDocument()
    expect(await screen.findByText('$1,500.00')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver tesorería' })).toHaveAttribute(
      'href',
      '/app/tesoreria',
    )
  })

  it('H-29.2: con tesoreria.cobro:CONSULTAR, /app/tesoreria muestra la pantalla', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('tesoreria.cobro:CONSULTAR', 'M-13')],
    })
    obtenerCatalogo.mockImplementation(async (ruta: string) => {
      if (ruta.startsWith('cobros?')) {
        return { contenido: [], pagina: 0, tamano: 20, totalElementos: 0, totalPaginas: 0 }
      }
      if (ruta === 'adeudos') {
        return { total: 0, pendiente: 0, vencido: 0, cobros: 0, clubes: [] }
      }
      if (ruta.startsWith('clubes?')) {
        return { contenido: [], pagina: 0, tamano: 100, totalElementos: 0, totalPaginas: 0 }
      }
      return []
    })

    montar('/app/tesoreria')

    expect(
      await screen.findByRole('heading', { name: 'Tesorería' }),
    ).toBeInTheDocument()
    expect(await screen.findByText('Aún no hay cobros registrados')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Tesorería/ })).toHaveAttribute(
      'href',
      '/app/tesoreria',
    )
  })

  it('H-29.2: sin tesoreria.cobro:CONSULTAR, su URL responde 403', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('tesoreria.cobro:CREAR', 'M-13')],
    })

    montar('/app/tesoreria')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
    expect(obtenerCatalogo).not.toHaveBeenCalled()
  })

  it('con sesión, /app/inexistente muestra la 404 dentro de la aplicación interna', async () => {
    obtenerSesion.mockResolvedValue({
      data: { session: { access_token: 'token-de-prueba' } },
      error: null,
    })

    montar('/app/inexistente')

    expect(
      await screen.findByRole('heading', { name: 'No encontramos lo que buscas' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('navigation', { name: 'Menú Ejecutivo' }),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver al inicio' })).toHaveAttribute(
      'href',
      '/app',
    )
  })

  it('H-02.4: sin permiso del módulo, la URL directa muestra 403 y no la página', async () => {
    iniciarSesion()

    montar('/app/organizacion')

    expect(
      await screen.findByRole('heading', {
        name: 'No tienes permiso para esta acción',
      }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('navigation', { name: 'Menú Ejecutivo' }),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('heading', { name: 'Organización' }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByText('Módulo de la aplicación interna en construcción.'),
    ).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver al inicio' })).toHaveAttribute(
      'href',
      '/app',
    )
  })

  it('H-02.4: con permiso del módulo, la URL directa muestra la página', async () => {
    iniciarSesion()

    montar('/app/partidos')

    expect(
      await screen.findByRole('heading', { name: 'Partidos' }),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('heading', {
        name: 'No tienes permiso para esta acción',
      }),
    ).not.toBeInTheDocument()
  })

  it('H-02.4: una subruta de un módulo sin permiso también muestra 403', async () => {
    iniciarSesion()

    montar('/app/organizacion/clubes')

    expect(
      await screen.findByRole('heading', {
        name: 'No tienes permiso para esta acción',
      }),
    ).toBeInTheDocument()
  })

  it('H-17.3 · DEC-234: /app/partidos/p1/validacion monta F-27 y no la 404', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('partidos.cedula:CONSULTAR', 'M-08')],
    })
    obtenerCatalogo.mockImplementation(async (ruta: string) => {
      if (ruta === 'partidos/p1/cedula') {
        return {
          id: 'c1',
          partido: {
            id: 'p1',
            equipoLocal: { id: 'e1', nombre: 'Halcones' },
            equipoVisitante: { id: 'e2', nombre: 'Toros' },
            inicio: '2031-03-09T10:00:00-06:00',
            estado: 'EN_CURSO',
          },
          estado: 'EN_CAPTURA',
          capturista: null,
          marcador: { golesLocal: null, golesVisitante: null, penalesLocal: null, penalesVisitante: null, noPresentado: null, porDefault: false, valorDemo: false },
          alineaciones: [],
          eventos: [],
          incidencias: [],
          observaciones: null,
          enviadaEn: null,
          plazoVenceEn: null,
          devueltaObservaciones: null,
          plazoVencido: false,
          aprobadaPor: null,
          aprobadaEn: null,
          aprobadaPorComision: false,
        }
      }
      return []
    })

    montar('/app/partidos/p1/validacion')

    expect(
      await screen.findByRole('heading', { name: 'Validación de la cédula' }),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('heading', { name: 'No encontramos lo que buscas' }),
    ).not.toBeInTheDocument()
  })

  it('H-17.3 · DEC-234: /app/cedulas?plazoVencido=true monta F-28 y no la 404', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [
        permiso('partidos.cedula:CONSULTAR', 'M-08'),
        permiso('partidos.cedula:APROBAR_VENCIDA', 'M-08'),
      ],
    })
    obtenerCatalogo.mockImplementation(async (ruta: string) =>
      ruta.startsWith('cedulas?')
        ? { contenido: [], pagina: 0, tamano: 20, totalElementos: 0, totalPaginas: 0 }
        : [],
    )

    montar('/app/cedulas?plazoVencido=true')

    expect(
      await screen.findByRole('heading', { name: 'Cédulas por validar' }),
    ).toBeInTheDocument()
    expect(await screen.findByText('No hay cédulas con el plazo vencido')).toBeInTheDocument()
    expect(
      screen.queryByRole('heading', { name: 'No encontramos lo que buscas' }),
    ).not.toBeInTheDocument()
  })

  it('H-17.3 · DEC-234: sin permisos de M-08, /app/cedulas responde 403 sin pedir la bandeja', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [permiso('tesoreria.cobro:CONSULTAR', 'M-13')],
    })

    montar('/app/cedulas')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
    expect(obtenerCatalogo).not.toHaveBeenCalledWith(expect.stringMatching(/^cedulas\?/))
  })

  const yoLiguilla = {
    ...yoCapturista,
    permisos: [
      permiso('partidos.partido:CONSULTAR', 'M-08'),
      permiso('temporadas.temporada:CONSULTAR', 'M-02'),
    ],
  }

  it('B-25.3 · DEC-303: con los dos permisos, /app/partidos/liguilla monta B-05', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue(yoLiguilla)

    montar('/app/partidos/liguilla')

    expect(await screen.findByRole('heading', { name: 'Liguilla', level: 1 })).toBeInTheDocument()
  })

  it('B-25.3 · DEC-303: la sección Partidos enlaza a «Liguilla» con los dos permisos', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue(yoLiguilla)

    montar('/app/partidos')

    expect(await screen.findByRole('link', { name: /Liguilla/ })).toHaveAttribute(
      'href',
      '/app/partidos/liguilla',
    )
  })

  it('B-25.3 · DEC-303: sin consultar temporadas, /app/partidos/liguilla responde 403', async () => {
    iniciarSesion()

    montar('/app/partidos/liguilla')

    expect(
      await screen.findByRole('heading', { name: 'No tienes permiso para esta acción' }),
    ).toBeInTheDocument()
  })

  it('H-17.3 · DEC-234: la sección Partidos enlaza a «Cédulas por validar» con APROBAR_VENCIDA', async () => {
    iniciarSesion()
    obtenerYo.mockResolvedValue({
      ...yoCapturista,
      permisos: [
        permiso('partidos.cedula:CONSULTAR', 'M-08'),
        permiso('partidos.cedula:APROBAR_VENCIDA', 'M-08'),
      ],
    })

    montar('/app/partidos')

    expect(await screen.findByRole('link', { name: /Cédulas por validar/ })).toHaveAttribute(
      'href',
      '/app/cedulas',
    )
  })

  it('H-02.4: con permiso, una subruta inexistente muestra 404 y no 403', async () => {
    iniciarSesion()

    // `/app/partidos/:partidoId` ya es el detalle (H-15.3): se usa una subruta que no existe.
    montar('/app/partidos/p1/inexistente')

    expect(
      await screen.findByRole('heading', { name: 'No encontramos lo que buscas' }),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('heading', {
        name: 'No tienes permiso para esta acción',
      }),
    ).not.toBeInTheDocument()
  })
})

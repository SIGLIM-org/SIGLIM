import {
  Building2,
  CalendarDays,
  ClipboardCheck,
  Gavel,
  Goal,
  IdCard,
  LayoutDashboard,
  Settings,
  Wallet,
  type LucideIcon,
} from 'lucide-react'
import { puedeVerModulo } from '@/features/seguridad/permisos'
import type { Permiso } from '@/features/seguridad/tipos'

export type EnlacePortal = {
  nombre: string
  ruta: string
}

export type SubseccionApp = {
  nombre: string
  ruta: string
  /** Permiso o permisos que hacen visible el enlace; basta con uno salvo con `requiereTodos`. */
  permiso: string | readonly string[]
  /** Exige todos los permisos de `permiso` en lugar de uno (DEC-116). */
  requiereTodos?: boolean
  descripcion: string
}

export type SeccionApp = EnlacePortal & {
  icono: LucideIcon
  /** Módulos del ERS que dan acceso a la sección. Vacío = siempre visible. */
  modulos: readonly string[]
  /**
   * Pantallas a las que se entra desde la página de la sección; no van en el menú lateral. Su ruta
   * puede no colgar del prefijo de la sección (p. ej. `/app/cedulas`): `seccionDeRuta` también la
   * reconoce (DEC-234).
   */
  subsecciones?: readonly SubseccionApp[]
  /**
   * Sección personal; en el menú solo aparece si la sesión tiene este permiso en ámbito PROPIO
   * (DEC-147). Sustituye la regla por módulos solo en el menú: `RutaConPermiso` sigue usando
   * `modulos`.
   */
  permisoPropio?: string
}

/** Datos de un permiso de `GET /api/v1/yo` que necesita el menú. */
export type PermisoMenu = Pick<Permiso, 'codigo' | 'modulo' | 'ambito'>

/**
 * Permisos de consulta propia (DEC-147, DEC-212). En ámbito PROPIO no abren secciones
 * administrativas: con los del jugador o tutor solo se ve «Mi información», y con los del Árbitro
 * (`arbitraje.designacion:CONSULTAR` y `arbitraje.disponibilidad:EDITAR`), «Mis designaciones» y no
 * Programación. En LIGA o CLUB cuentan como siempre.
 */
export const PERMISOS_CONSULTA_PROPIA: readonly string[] = [
  'registros.registro:CONSULTAR',
  'registros.documento:CONSULTAR',
  'partidos.partido:CONSULTAR',
  'disciplina.expediente:CONSULTAR',
  'arbitraje.designacion:CONSULTAR',
  'arbitraje.disponibilidad:EDITAR',
]

/** ¿La sesión tiene este permiso en ámbito PROPIO? (DEC-147). */
export function tienePermisoPropio(permisos: readonly PermisoMenu[], codigo: string): boolean {
  return permisos.some((permiso) => permiso.codigo === codigo && permiso.ambito === 'PROPIO')
}

/** Navegación del portal público según F-01, ampliada con las páginas de B-26.2 (B-10, RF-085 a RF-088). */
export const enlacesPortal: EnlacePortal[] = [
  { nombre: 'Programación', ruta: '/' },
  { nombre: 'Resultados', ruta: '/resultados' },
  { nombre: 'Tablas de posiciones', ruta: '/tabla' },
  { nombre: 'Calendario', ruta: '/calendario' },
  { nombre: 'Comunicados', ruta: '/comunicados' },
  { nombre: 'Sanciones', ruta: '/sanciones' },
  { nombre: 'Equipos', ruta: '/equipos' },
]

/**
 * Menú Ejecutivo de F-07 y correspondencia con los módulos del ERS.
 *
 * **[PROPUESTA]** La navegación final sigue abierta (PEN-014): esta tabla es una
 * hipótesis de trabajo, no una regla de negocio. Inicio se muestra siempre.
 *
 * M-14 (notificaciones) no tiene sección: los avisos se consultan desde la
 * campana (F-09, RF-142), no desde el menú lateral.
 *
 * «Mi información» es la sección personal del jugador o tutor (F-35, DEC-147) y «Mis
 * designaciones», la del Árbitro (DEC-212): se muestran con `permisoPropio` en ámbito PROPIO y no
 * por módulo, y los `PERMISOS_CONSULTA_PROPIA` en ámbito PROPIO no abren las demás secciones.
 */
export const seccionesApp: SeccionApp[] = [
  { nombre: 'Inicio', ruta: '/app', icono: LayoutDashboard, modulos: [] },
  {
    nombre: 'Mi información',
    ruta: '/app/mi-informacion',
    icono: IdCard,
    modulos: ['M-04'],
    permisoPropio: 'registros.registro:CONSULTAR',
  },
  {
    nombre: 'Mis designaciones',
    ruta: '/app/mis-designaciones',
    icono: ClipboardCheck,
    modulos: ['M-05'],
    permisoPropio: 'arbitraje.designacion:CONSULTAR',
  },
  {
    nombre: 'Organización',
    ruta: '/app/organizacion',
    icono: Building2,
    modulos: ['M-03', 'M-04'],
    subsecciones: [
      {
        nombre: 'Clubes',
        ruta: '/app/organizacion/clubes',
        permiso: 'organizacion.club:CONSULTAR',
        descripcion: 'Clubes de la liga y sus equipos.',
      },
      {
        nombre: 'Afiliaciones',
        ruta: '/app/organizacion/afiliaciones',
        permiso: [
          'organizacion.afiliacion:CAPTURAR',
          'organizacion.afiliacion:APROBAR',
        ],
        descripcion: 'Tarjetón del club por temporada.',
      },
      {
        // B-09: la Directiva registra y la Presidencia dictamina; basta uno de los dos permisos.
        nombre: 'Ventas y plazas',
        ruta: '/app/organizacion/operaciones-equipo',
        permiso: [
          'organizacion.venta:SOLICITAR',
          'organizacion.venta:APROBAR',
        ],
        descripcion: 'Venta de un equipo y conservación de su plaza.',
      },
      {
        // Plantilla F-17 (DEC-108, DEC-116): exige consultar registros, equipos y clubes a la vez, así
        // que la Comisión y el jugador o tutor, que solo consultan registros, no la ven. El alta ya no
        // va en el menú: se abre desde «Registrar jugador» de la plantilla, con EDITAR.
        nombre: 'Jugadores',
        ruta: '/app/organizacion/jugadores',
        permiso: [
          'registros.registro:CONSULTAR',
          'organizacion.equipo:CONSULTAR',
          'organizacion.club:CONSULTAR',
        ],
        requiereTodos: true,
        descripcion: 'Plantilla de cada equipo con el estado y la elegibilidad de sus jugadores.',
      },
      {
        // Bandeja de la liga (DEC-111): con VALIDAR; la Comisión consulta registros, pero no valida.
        nombre: 'Validación de registros',
        ruta: '/app/organizacion/registros',
        permiso: 'registros.registro:VALIDAR',
        descripcion: 'Revisión de documentos y activación de jugadores.',
      },
    ],
  },
  {
    nombre: 'Programación',
    ruta: '/app/programacion',
    icono: CalendarDays,
    modulos: ['M-05', 'M-06', 'M-07', 'M-10'],
    subsecciones: [
      {
        nombre: 'Jornadas',
        ruta: '/app/programacion/jornadas',
        permiso: 'programacion.jornada:CONSULTAR',
        descripcion: 'Programación manual y validación de conflictos.',
      },
      {
        nombre: 'Canchas',
        ruta: '/app/programacion/canchas',
        permiso: 'canchas.cancha:CONSULTAR',
        descripcion: 'Catálogo, disponibilidad y bloqueos.',
      },
      {
        // B-07: captura la Directiva o el Secretario, dictamina la Presidencia y el Secretario genera
        // el oficio; basta uno de los tres permisos (DEC-136, [PROPUESTA]).
        nombre: 'Trámites de cancha',
        ruta: '/app/programacion/tramites-cancha',
        permiso: [
          'canchas.solicitud:CREAR',
          'canchas.solicitud:APROBAR',
          'canchas.oficio:GENERAR',
        ],
        descripcion: 'Préstamo, comodato y oferta de canchas con número de oficio.',
      },
      {
        nombre: 'Árbitros',
        ruta: '/app/programacion/arbitros',
        permiso: 'arbitraje.arbitro:CONSULTAR',
        descripcion: 'Árbitros presentados por los clubes y su validación.',
      },
      {
        // F-24 (DEC-209): la jornada se arma con los partidos y los árbitros, así que exige los tres
        // permisos. El Árbitro, con designacion:CONSULTAR PROPIO, usa «Mis designaciones».
        nombre: 'Designaciones',
        ruta: '/app/programacion/designaciones',
        permiso: [
          'arbitraje.designacion:CONSULTAR',
          'arbitraje.arbitro:CONSULTAR',
          'partidos.partido:CONSULTAR',
        ],
        requiereTodos: true,
        descripcion: 'Árbitros de cada partido de la jornada.',
      },
      {
        // B-04 / UI-018 (B-24.2): la genera el Programador y la valida el Presidente; basta uno de los dos
        // permisos (DEC-315).
        nombre: 'Ascensos y descensos',
        ruta: '/app/programacion/ascensos-descensos',
        permiso: ['competencias.propuesta:GENERAR', 'competencias.propuesta:APROBAR'],
        descripcion: 'Propuesta de equipos que suben y bajan de categoría, y su validación.',
      },
    ],
  },
  {
    nombre: 'Partidos',
    ruta: '/app/partidos',
    icono: Goal,
    modulos: ['M-08'],
    subsecciones: [
      {
        // F-28 (DEC-234, [PROPUESTA]): quien valida; quien solo consulta cédulas las ve desde F-25. Su
        // ruta no cuelga de /app/partidos: seccionDeRuta la reconoce como subsección.
        nombre: 'Cédulas por validar',
        ruta: '/app/cedulas',
        permiso: ['partidos.cedula:APROBAR', 'partidos.cedula:APROBAR_VENCIDA'],
        descripcion: 'Cédulas enviadas a validación, con el plazo del árbitro.',
      },
      {
        // F-29 (H-18.2, DEC-270): elegir temporada y grupo pide también consultar temporadas.
        nombre: 'Tabla de posiciones',
        ruta: '/app/partidos/tabla',
        permiso: ['partidos.partido:CONSULTAR', 'temporadas.temporada:CONSULTAR'],
        requiereTodos: true,
        descripcion: 'Tabla calculada de cada grupo, con el criterio de cada empate y el sorteo.',
      },
      {
        // B-05 / UI-019 (B-25.3, DEC-303): mismos permisos que F-29 para elegir temporada y grupo.
        nombre: 'Liguilla',
        ruta: '/app/partidos/liguilla',
        permiso: ['partidos.partido:CONSULTAR', 'temporadas.temporada:CONSULTAR'],
        requiereTodos: true,
        descripcion: 'Cruces de la fase final de cada grupo, sus partidos y el campeón.',
      },
    ],
  },
  {
    nombre: 'Disciplina',
    ruta: '/app/disciplina',
    icono: Gavel,
    modulos: ['M-09'],
    subsecciones: [
      {
        // B-02 / UI-016 (B-20.2): lista de castigados y su publicación en el portal (RF-066, RF-068).
        nombre: 'Castigados',
        ruta: '/app/disciplina/castigados',
        permiso: 'disciplina.expediente:CONSULTAR',
        descripcion: 'Sanciones vigentes de todos los sujetos y su publicación en el portal.',
      },
      {
        // F-30 y F-31 (H-27.3): bandeja, expediente y resolución cuelgan de esta ruta.
        nombre: 'Expedientes',
        ruta: '/app/disciplina/expedientes',
        permiso: 'disciplina.expediente:CONSULTAR',
        descripcion: 'Expedientes abiertos por las incidencias: revisión y resolución con sanción.',
      },
      {
        // B-03 / UI-017 (B-21.2): interponer y resolver recursos de inconformidad (RF-067).
        nombre: 'Recursos',
        ruta: '/app/disciplina/recursos',
        permiso: 'disciplina.expediente:CONSULTAR',
        descripcion: 'Recursos de inconformidad contra las resoluciones y su segunda instancia.',
      },
      {
        nombre: 'Catálogos',
        ruta: '/app/disciplina/catalogos',
        permiso: 'disciplina.catalogo:EDITAR',
        descripcion: 'Tipos de incidencia y artículos del reglamento.',
      },
    ],
  },
  {
    nombre: 'Tesorería',
    ruta: '/app/tesoreria',
    icono: Wallet,
    modulos: ['M-13'],
  },
  {
    nombre: 'Administración',
    ruta: '/app/administracion',
    icono: Settings,
    modulos: ['M-01', 'M-02', 'M-11', 'M-12'],
    subsecciones: [
      {
        nombre: 'Temporadas',
        ruta: '/app/administracion/temporadas',
        permiso: 'temporadas.temporada:CONSULTAR',
        descripcion: 'Ciclos deportivos, activación y cierre.',
      },
      {
        nombre: 'Usuarios',
        ruta: '/app/administracion/usuarios',
        permiso: 'seguridad.usuario:CONSULTAR',
        descripcion: 'Cuentas, roles y ámbitos de acceso.',
      },
      {
        nombre: 'Roles y permisos',
        ruta: '/app/administracion/roles',
        permiso: 'seguridad.rol:CONSULTAR',
        descripcion: 'Matriz de permisos y solicitudes de control dual.',
      },
      {
        nombre: 'Comunicados',
        ruta: '/app/administracion/comunicados',
        permiso: [
          'publicacion.comunicado:REDACTAR',
          'publicacion.comunicado:APROBAR',
        ],
        descripcion: 'Redacción, aprobación y publicación de comunicados.',
      },
      {
        nombre: 'Reportes',
        ruta: '/app/administracion/reportes',
        permiso: 'reportes.reporte:CONSULTAR',
        descripcion: 'Reportes REP-001 a REP-014 con filtros y descarga en Excel o PDF.',
      },
      {
        nombre: 'Auditoría',
        ruta: '/app/administracion/auditoria',
        permiso: 'auditoria.registro:CONSULTAR',
        descripcion: 'Consulta de las operaciones críticas registradas.',
      },
    ],
  },
]

/**
 * Secciones que puede ver el usuario según los permisos de `GET /api/v1/yo`.
 * Inicio siempre está presente (H-01.3). Una sección con `permisoPropio` exige ese permiso en
 * ámbito PROPIO; para las demás no cuentan los `PERMISOS_CONSULTA_PROPIA` en ámbito PROPIO, así que
 * el jugador o tutor ve solo Inicio y Mi información (DEC-147), y el Árbitro, Inicio, Mis
 * designaciones y Partidos, este último por la cédula (DEC-212).
 */
export function seccionesPermitidas(permisos: readonly PermisoMenu[]): SeccionApp[] {
  const administrativos = permisos.filter(
    ({ codigo, ambito }) => !(ambito === 'PROPIO' && PERMISOS_CONSULTA_PROPIA.includes(codigo)),
  )

  return seccionesApp.filter((seccion) =>
    seccion.permisoPropio
      ? tienePermisoPropio(permisos, seccion.permisoPropio)
      : puedeVerModulo(administrativos, seccion.modulos),
  )
}

/**
 * Sección del Menú Ejecutivo a la que pertenece una ruta de `/app`: la de su prefijo o la que tiene
 * esa ruta como subsección, aunque no cuelgue de su prefijo (`/app/cedulas` es de Partidos, DEC-234),
 * para que `RutaConPermiso` la cubra con los módulos de la sección. Devuelve `undefined` para las
 * rutas desconocidas, para que muestren la 404 y no la 403 (H-02.4, VAL-024).
 */
export function seccionDeRuta(pathname: string): SeccionApp | undefined {
  const inicio = seccionesApp.find(({ ruta }) => ruta === '/app')

  if (pathname === '/app' || pathname === '/app/') {
    return inicio
  }

  const pertenece = (ruta: string) => pathname === ruta || pathname.startsWith(`${ruta}/`)

  return seccionesApp.find(
    ({ ruta, subsecciones = [] }) =>
      ruta !== '/app' && (pertenece(ruta) || subsecciones.some((subseccion) => pertenece(subseccion.ruta))),
  )
}

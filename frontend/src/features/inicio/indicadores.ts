import type { Ambito, Permiso } from '@/features/seguridad/tipos'

/** Datos de un permiso de `GET /api/v1/yo` que necesita el Inicio. */
export type PermisoInicio = Pick<Permiso, 'codigo' | 'ambito' | 'clubId'>

/**
 * Condición de visibilidad de un indicador: todos los permisos de `todos` y, si se da, al menos
 * uno de `alguno`, en alguno de los `ambitos` (por omisión, cualquiera). Es una ayuda de interfaz:
 * el listado del backend vuelve a aplicar el permiso y el ámbito (ADR-0007).
 */
export type Requisito = {
  todos?: readonly string[]
  alguno?: readonly string[]
  ambitos?: readonly Ambito[]
}

/**
 * Pendiente de Inicio que se cuenta con el `totalElementos` de un listado existente (F-07, F-08,
 * UI-002). `consulta` es la ruta del API con sus filtros, sin `pagina` ni `tamano`.
 */
export type IndicadorPendiente = {
  id: string
  titulo: string
  descripcion: string
  consulta: string
  /** Pantalla donde se atiende el pendiente; puede depender de los permisos de la sesión. */
  ruta: string | ((permisos: readonly PermisoInicio[]) => string)
  requisito: Requisito
}

/** ¿La sesión tiene `codigo` en alguno de los ámbitos? Sin ámbitos, en cualquiera. */
export function tienePermisoEn(
  permisos: readonly PermisoInicio[],
  codigo: string,
  ambitos?: readonly Ambito[],
): boolean {
  return permisos.some(
    (permiso) =>
      permiso.codigo === codigo && (!ambitos || ambitos.includes(permiso.ambito)),
  )
}

/** ¿La sesión cumple el requisito? Un requisito sin permisos no concede nada. */
export function cumpleRequisito(
  permisos: readonly PermisoInicio[],
  { todos = [], alguno = [], ambitos }: Requisito,
): boolean {
  if (todos.length === 0 && alguno.length === 0) {
    return false
  }

  return (
    todos.every((codigo) => tienePermisoEn(permisos, codigo, ambitos)) &&
    (alguno.length === 0 || alguno.some((codigo) => tienePermisoEn(permisos, codigo, ambitos)))
  )
}

const LIGA: readonly Ambito[] = ['LIGA']

/**
 * Pendientes de Inicio por permiso. Los de F-07 (jornadas, afiliaciones, permisos y recursos) y los
 * de cada bandeja de la liga, el árbitro y el capturista son **[PROPUESTA]**: solo F-07 y F-08
 * tienen maqueta aprobada y la navegación final sigue abierta (PEN-014). El orden es el de la
 * pantalla.
 */
export const indicadoresPendientes: readonly IndicadorPendiente[] = [
  {
    id: 'publicaciones',
    titulo: 'Publicaciones por aprobar',
    descripcion: 'Jornadas y comunicados enviados a revisión.',
    consulta: 'publicaciones/pendientes',
    ruta: (permisos) =>
      tienePermisoEn(permisos, 'programacion.jornada:APROBAR', LIGA)
        ? '/app/programacion/jornadas'
        : '/app/administracion/comunicados',
    requisito: {
      alguno: ['programacion.jornada:APROBAR', 'publicacion.comunicado:APROBAR'],
      ambitos: LIGA,
    },
  },
  {
    id: 'afiliaciones',
    titulo: 'Afiliaciones por aprobar',
    descripcion: 'Tarjetones solicitados por los clubes.',
    consulta: 'afiliaciones?estado=SOLICITADA',
    ruta: '/app/organizacion/afiliaciones',
    requisito: {
      alguno: ['organizacion.afiliacion:APROBAR', 'organizacion.afiliacion:CAPTURAR'],
      ambitos: LIGA,
    },
  },
  {
    id: 'permisos',
    titulo: 'Cambios de permisos por aprobar',
    descripcion: 'Pares de permisos incompatibles que esperan dictamen.',
    consulta: 'solicitudes-cambio-permisos?estado=SOLICITADO',
    ruta: '/app/administracion/roles',
    requisito: { todos: ['seguridad.permisos:APROBAR_INCOMPATIBLE'], ambitos: LIGA },
  },
  {
    id: 'recursos',
    titulo: 'Recursos por resolver',
    descripcion: 'Expedientes con recurso interpuesto por un club.',
    consulta: 'expedientes?estado=EN_RECURSO',
    ruta: '/app/disciplina/expedientes',
    requisito: {
      todos: ['disciplina.recurso:RESOLVER', 'disciplina.expediente:CONSULTAR'],
      ambitos: LIGA,
    },
  },
  {
    id: 'ventas',
    titulo: 'Ventas de equipo por autorizar',
    descripcion: 'Ventas y conservaciones de plaza solicitadas.',
    consulta: 'operaciones-equipo?estado=SOLICITADA',
    ruta: '/app/organizacion/operaciones-equipo',
    requisito: { todos: ['organizacion.venta:APROBAR'], ambitos: LIGA },
  },
  {
    id: 'registros',
    titulo: 'Registros por validar',
    descripcion: 'Jugadores con documentos e identidad por revisar.',
    consulta: 'registros-jugador?estado=PENDIENTE_VALIDACION&orden=creadoEn%2Casc',
    ruta: '/app/organizacion/registros',
    requisito: { todos: ['registros.registro:VALIDAR'], ambitos: LIGA },
  },
  {
    id: 'comunicados',
    titulo: 'Comunicados en borrador',
    descripcion: 'Redactados y aún sin enviar a revisión.',
    consulta: 'comunicados?estado=BORRADOR',
    ruta: '/app/administracion/comunicados',
    requisito: { todos: ['publicacion.comunicado:REDACTAR'], ambitos: LIGA },
  },
  {
    id: 'cobros-vencidos',
    titulo: 'Cobros vencidos',
    descripcion: 'Cobros que terminaron su periodo sin pagarse.',
    consulta: 'cobros?estado=VENCIDO',
    ruta: '/app/tesoreria',
    requisito: { todos: ['tesoreria.cobro:CREAR', 'tesoreria.cobro:CONSULTAR'], ambitos: LIGA },
  },
  {
    id: 'expedientes-abiertos',
    titulo: 'Expedientes abiertos',
    descripcion: 'Incidencias que aún no entran a revisión.',
    consulta: 'expedientes?estado=ABIERTO',
    ruta: '/app/disciplina/expedientes',
    requisito: {
      todos: ['disciplina.expediente:RESOLVER', 'disciplina.expediente:CONSULTAR'],
      ambitos: LIGA,
    },
  },
  {
    id: 'expedientes-revision',
    titulo: 'Expedientes en revisión',
    descripcion: 'Revisión iniciada, falta la resolución.',
    consulta: 'expedientes?estado=EN_REVISION',
    ruta: '/app/disciplina/expedientes',
    requisito: {
      todos: ['disciplina.expediente:RESOLVER', 'disciplina.expediente:CONSULTAR'],
      ambitos: LIGA,
    },
  },
  {
    id: 'arbitros',
    titulo: 'Árbitros por validar',
    descripcion: 'Presentados por los clubes, sin dictamen.',
    consulta: 'arbitros?estado=PROPUESTO',
    ruta: '/app/programacion/arbitros',
    requisito: { todos: ['arbitraje.arbitro:VALIDAR'], ambitos: LIGA },
  },
  {
    id: 'cedulas-vencidas',
    titulo: 'Cédulas con plazo vencido',
    descripcion: 'El árbitro no las validó a tiempo; las aprueba la Comisión.',
    consulta: 'cedulas?estado=PENDIENTE_VALIDACION&plazoVencido=true',
    ruta: '/app/cedulas',
    requisito: {
      todos: ['partidos.cedula:APROBAR_VENCIDA', 'partidos.cedula:CONSULTAR'],
      ambitos: LIGA,
    },
  },
  {
    id: 'cedulas-captura',
    titulo: 'Cédulas en captura',
    descripcion: 'Abiertas y sin enviar a validación.',
    consulta: 'cedulas?estado=EN_CAPTURA',
    ruta: '/app/cedulas',
    requisito: { todos: ['partidos.cedula:CAPTURAR', 'partidos.cedula:CONSULTAR'] },
  },
  {
    id: 'cedulas-devueltas',
    titulo: 'Cédulas devueltas',
    descripcion: 'El árbitro pidió corregirlas antes de aprobar.',
    consulta: 'cedulas?estado=DEVUELTA',
    ruta: '/app/cedulas',
    requisito: { todos: ['partidos.cedula:CAPTURAR', 'partidos.cedula:CONSULTAR'] },
  },
  {
    id: 'cedulas-por-validar',
    titulo: 'Cédulas por validar',
    descripcion: 'Enviadas por el capturista; las aprueba o devuelve el árbitro central.',
    consulta: 'cedulas?estado=PENDIENTE_VALIDACION',
    ruta: '/app/cedulas',
    requisito: {
      todos: ['partidos.cedula:APROBAR', 'partidos.cedula:CONSULTAR'],
      ambitos: ['PROPIO'],
    },
  },
]

/** Pendientes que la sesión puede ver, en el orden de {@link indicadoresPendientes}. */
export function indicadoresVisibles(permisos: readonly PermisoInicio[]): IndicadorPendiente[] {
  return indicadoresPendientes.filter(({ requisito }) => cumpleRequisito(permisos, requisito))
}

/** Ruta de un indicador para la sesión. */
export function rutaDe(indicador: IndicadorPendiente, permisos: readonly PermisoInicio[]): string {
  return typeof indicador.ruta === 'function' ? indicador.ruta(permisos) : indicador.ruta
}

/** Clubes de las asignaciones con ámbito CLUB, sin repetir (F-08). */
export function clubesDeSesion(permisos: readonly PermisoInicio[]): string[] {
  return [
    ...new Set(
      permisos
        .filter((permiso) => permiso.ambito === 'CLUB' && permiso.clubId)
        .map((permiso) => permiso.clubId as string),
    ),
  ]
}

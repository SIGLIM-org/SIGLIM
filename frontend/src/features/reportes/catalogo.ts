/**
 * Catálogo de reportes de B-06 (B-28.2, RF-091): las rutas, códigos y filtros de
 * `GET /reportes/{rep}` (convenciones de API §6.12). REP-011 no aparece: es la exportación.
 *
 * La pantalla ofrece las fechas, las listas cerradas, el texto libre y los identificadores que
 * tienen un catálogo simple (temporada, club y cancha). Los demás identificadores del contrato
 * (categoría, grupo, jornada, equipo, partido, árbitro, artículo y usuario) no se ofrecen todavía:
 * necesitan selectores en cascada o de un registro concreto **[PROPUESTA]**.
 */

export type TipoFiltro = 'FECHA' | 'LISTA' | 'TEXTO' | 'TEMPORADA' | 'CLUB' | 'CANCHA'

export type FiltroReporte = {
  /** Nombre del parámetro en la URL de la API. */
  nombre: string
  etiqueta: string
  tipo: TipoFiltro
  /** Valores de una lista cerrada con su texto. */
  valores?: readonly { valor: string; etiqueta: string }[]
}

export type GrupoReporte = 'Competencia' | 'Disciplina' | 'Arbitraje' | 'Administración'

export type DefinicionReporte = {
  ruta: string
  codigo: string
  titulo: string
  grupo: GrupoReporte
  descripcion: string
  filtros: readonly FiltroReporte[]
  /** Permiso adicional al de consultar reportes (REP-010 exige el de auditoría). */
  permisoExtra?: string
}

const desde: FiltroReporte = { nombre: 'desde', etiqueta: 'Desde', tipo: 'FECHA' }
const hasta: FiltroReporte = { nombre: 'hasta', etiqueta: 'Hasta', tipo: 'FECHA' }
const temporada: FiltroReporte = { nombre: 'temporadaId', etiqueta: 'Temporada', tipo: 'TEMPORADA' }
const club: FiltroReporte = { nombre: 'clubId', etiqueta: 'Club', tipo: 'CLUB' }
const cancha: FiltroReporte = { nombre: 'canchaId', etiqueta: 'Cancha', tipo: 'CANCHA' }
const vigenteEn: FiltroReporte = { nombre: 'vigenteEn', etiqueta: 'Vigente el', tipo: 'FECHA' }

function lista(nombre: string, etiqueta: string, valores: Record<string, string>): FiltroReporte {
  return {
    nombre,
    etiqueta,
    tipo: 'LISTA',
    valores: Object.entries(valores).map(([valor, texto]) => ({ valor, etiqueta: texto })),
  }
}

export const REPORTES: readonly DefinicionReporte[] = [
  {
    ruta: 'programacion',
    codigo: 'REP-001',
    titulo: 'Programación',
    grupo: 'Competencia',
    descripcion: 'Partidos por fecha, con categoría, jornada, equipos, cancha y estado.',
    filtros: [desde, hasta, cancha],
  },
  {
    ruta: 'resultados',
    codigo: 'REP-002',
    titulo: 'Resultados',
    grupo: 'Competencia',
    descripcion: 'Resultados oficiales vigentes por jornada, con penales y origen.',
    filtros: [temporada],
  },
  {
    ruta: 'tabla',
    codigo: 'REP-003',
    titulo: 'Tabla de posiciones',
    grupo: 'Competencia',
    descripcion: 'Posiciones calculadas de cada grupo a partir de los resultados oficiales.',
    filtros: [temporada],
  },
  {
    ruta: 'ascensos',
    codigo: 'REP-008',
    titulo: 'Ascensos y descensos propuestos',
    grupo: 'Competencia',
    descripcion: 'Movimientos de categoría propuestos al cierre de la temporada.',
    filtros: [temporada],
  },
  {
    ruta: 'uso-canchas',
    codigo: 'REP-009',
    titulo: 'Uso de canchas',
    grupo: 'Competencia',
    descripcion: 'Partidos y minutos ocupados por cancha y día.',
    filtros: [desde, hasta, cancha],
  },
  {
    ruta: 'castigados',
    codigo: 'REP-004',
    titulo: 'Castigados',
    grupo: 'Disciplina',
    descripcion: 'Jugadores con suspensión o baja vigente en la fecha elegida (hoy, si no eliges).',
    filtros: [vigenteEn, club],
  },
  {
    ruta: 'sanciones',
    codigo: 'REP-005',
    titulo: 'Sanciones',
    grupo: 'Disciplina',
    descripcion: 'Sanciones resueltas por expediente, con su artículo y vigencia.',
    filtros: [lista('estado', 'Estado', { VIGENTE: 'Vigente', CUMPLIDA: 'Cumplida', REVOCADA: 'Revocada' }), vigenteEn],
  },
  {
    ruta: 'historial',
    codigo: 'REP-007',
    titulo: 'Historial de equipo o jugador',
    grupo: 'Disciplina',
    descripcion: 'Altas, bajas y cambios de registros y equipos, con su motivo.',
    filtros: [temporada, club],
  },
  {
    ruta: 'cedulas',
    codigo: 'REP-006',
    titulo: 'Cédulas',
    grupo: 'Arbitraje',
    descripcion: 'Estado de las cédulas, árbitro central, envío, plazo y aprobación.',
    filtros: [
      desde,
      hasta,
      lista('estado', 'Estado', {
        EN_CAPTURA: 'En captura',
        PENDIENTE_VALIDACION: 'Pendiente de validación',
        DEVUELTA: 'Devuelta',
        APROBADA: 'Aprobada',
      }),
    ],
  },
  {
    ruta: 'arbitros',
    codigo: 'REP-013',
    titulo: 'Árbitros y designaciones',
    grupo: 'Arbitraje',
    descripcion: 'Designaciones vigentes por árbitro, partido, cancha y función.',
    filtros: [club, desde, hasta],
  },
  {
    ruta: 'afiliaciones',
    codigo: 'REP-014',
    titulo: 'Afiliaciones de la temporada',
    grupo: 'Administración',
    descripcion: 'Solicitudes de afiliación de los clubes y sus categorías.',
    filtros: [
      temporada,
      lista('estado', 'Estado', { SOLICITADA: 'Solicitada', APROBADA: 'Aprobada', RECHAZADA: 'Rechazada' }),
    ],
  },
  {
    ruta: 'adeudos',
    codigo: 'REP-012',
    titulo: 'Adeudos y pagos',
    grupo: 'Administración',
    descripcion: 'Cobros por club y equipo, con su estado y pago.',
    filtros: [
      club,
      lista('estado', 'Estado', {
        PENDIENTE: 'Pendiente',
        PAGADO: 'Pagado',
        RECHAZADO: 'Rechazado',
        VENCIDO: 'Vencido',
      }),
      desde,
      hasta,
    ],
  },
  {
    ruta: 'auditoria',
    codigo: 'REP-010',
    titulo: 'Auditoría',
    grupo: 'Administración',
    descripcion: 'Operaciones críticas registradas, sin el detalle técnico.',
    filtros: [
      { nombre: 'modulo', etiqueta: 'Módulo (p. ej. M-08)', tipo: 'TEXTO' },
      { nombre: 'accion', etiqueta: 'Operación (p. ej. APROBAR_CEDULA)', tipo: 'TEXTO' },
      desde,
      hasta,
    ],
    permisoExtra: 'auditoria.registro:CONSULTAR',
  },
]

export const GRUPOS: readonly GrupoReporte[] = ['Competencia', 'Disciplina', 'Arbitraje', 'Administración']

export function reporteDeRuta(ruta: string | null): DefinicionReporte | undefined {
  return REPORTES.find((reporte) => reporte.ruta === ruta)
}

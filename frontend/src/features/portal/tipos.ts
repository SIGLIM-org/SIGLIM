/**
 * Respuestas del portal público (`/api/v1/publico`), con la forma exacta de convenciones de API §8.
 * Los campos opcionales son los que el backend omite cuando no existen.
 *
 * Refs: H-19.2, RF-082, RF-083, RF-084, RF-089
 */

/** Equipo, categoría, grupo o temporada en una respuesta del portal: solo identificador y nombre. */
export type ReferenciaPublica = {
  id: string
  nombre: string
}

export type TipoCategoriaPublica = 'INFANTIL' | 'LIBRE' | 'VETERANOS'

/** El portal solo publica temporadas activas o cerradas (DEC-247). */
export type EstadoTemporadaPublica = 'ACTIVA' | 'CERRADA'

export type CategoriaPublica = {
  /** Id de la categoría del catálogo: el mismo que acepta el filtro `categoriaId`. */
  id: string
  nombre: string
  tipo: TipoCategoriaPublica
  orden: number
  /** Por nombre; una categoría sin grupos trae `[]`. */
  grupos: ReferenciaPublica[]
}

/** `GET /publico/temporada` (DEC-247). */
export type TemporadaPublica = {
  id: string
  nombre: string
  estado: EstadoTemporadaPublica
  fechaInicio: string
  fechaFin?: string
  /** Los parámetros vigentes son de demostración: rótulo «no oficial» (DEC-72). */
  parametrosDemo: boolean
  /** Por su `orden`. */
  categorias: CategoriaPublica[]
}

export type JornadaPublica = {
  numero: number
  faseFinal: boolean
}

/** Estados que puede traer la programación pública: los `CANCELADO` no se publican (DEC-248). */
export type EstadoPartidoPublico =
  | 'PROGRAMADO'
  | 'EN_CURSO'
  | 'FINALIZADO'
  | 'SUSPENDIDO'
  | 'REPROGRAMADO'

export type PartidoPublico = {
  id: string
  /** ISO 8601 con el desplazamiento de la zona de la liga. */
  inicio: string
  estado: EstadoPartidoPublico
  categoria: ReferenciaPublica
  grupo: ReferenciaPublica
  jornada: JornadaPublica
  equipoLocal: ReferenciaPublica
  equipoVisitante: ReferenciaPublica
  cancha: { nombre: string }
  /** Se omite si la cancha no tiene sede. */
  sede?: string
}

/** `GET /publico/programacion` (DEC-248): el rango aplicado y sus partidos, sin paginar. */
export type ProgramacionPublica = {
  desde: string
  hasta: string
  partidos: PartidoPublico[]
}

export type MarcadorPublico = {
  golesLocal: number
  golesVisitante: number
  /** Se omiten si no hubo tanda de penales. */
  penalesLocal?: number
  penalesVisitante?: number
  porDefault: boolean
}

export type ResultadoPublico = {
  partidoId: string
  inicio: string
  categoria: ReferenciaPublica
  grupo: ReferenciaPublica
  jornada: JornadaPublica
  equipoLocal: ReferenciaPublica
  equipoVisitante: ReferenciaPublica
  marcador: MarcadorPublico
  version: number
  /** `version > 1`: el resultado se corrigió por resolución (RF-052). */
  corregido: boolean
  oficialDesde: string
}

/** `GET /publico/resultados` (DEC-249): del más reciente al más antiguo, sin paginar. */
export type ResultadosPublicos = {
  desde: string
  hasta: string
  resultados: ResultadoPublico[]
}

export type FilaTablaPublica = {
  /** Los empates totales comparten posición. */
  posicion: number
  equipo: ReferenciaPublica
  pj: number
  pg: number
  pe: number
  pp: number
  gf: number
  gc: number
  dg: number
  puntos: number
}

/** `GET /publico/grupos/{id}/tabla` (DEC-250). */
export type TablaPublica = {
  temporada: ReferenciaPublica
  categoria: ReferenciaPublica
  grupo: ReferenciaPublica
  parametrosDemo: boolean
  filas: FilaTablaPublica[]
}

export type EstadisticaJugadorPublica = {
  /** Nombre y primer apellido: sin identificadores de la persona ni del registro (DEC-273). */
  jugador: string
  equipo: ReferenciaPublica
  partidos: number
  goles: number
  autogoles: number
  tarjetasAmarillas: number
  tarjetasRojas: number
}

/**
 * `GET /publico/grupos/{id}/estadisticas-jugador` (B-17.1, DEC-273): solo los jugadores con un
 * consentimiento no revocado de difusión, sin paginar, como la tabla del portal.
 */
export type EstadisticasJugadorPublicas = {
  temporada: ReferenciaPublica
  categoria: ReferenciaPublica
  grupo: ReferenciaPublica
  jugadores: EstadisticaJugadorPublica[]
}

/** Filtros que aceptan la programación y los resultados del portal. */
export type FiltroConsultaPortal = {
  desde?: string
  hasta?: string
  categoriaId?: string
  grupoId?: string
  equipoId?: string
}

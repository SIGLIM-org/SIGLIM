/**
 * Respuestas del portal público (`/api/v1/publico`), con la forma exacta de convenciones de API §8.
 * En las de H-19.1 los campos opcionales se omiten cuando no existen; en las de B-26.1 (al final)
 * vienen presentes con `null`.
 *
 * Refs: H-19.2, B-26.2, RF-082 a RF-089
 */

import type { SujetoSancion, TipoSancion } from '@/features/disciplina/tipos'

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

/*
 * Respuestas de B-26.1 (DEC-276 a DEC-279). A diferencia de las de arriba, en estas los opcionales
 * vienen **presentes con `null`**, no se omiten (convenciones de API §8).
 */

/** Marcador oficial vigente de un partido del calendario; penales `null` si no hubo tanda. */
export type ResultadoCalendario = {
  golesLocal: number
  golesVisitante: number
  penalesLocal: number | null
  penalesVisitante: number | null
  porDefault: boolean
}

/** Partido no cancelado de una jornada publicada, por `inicio`. */
export type PartidoJugadoCalendario = {
  id: string
  descanso: false
  inicio: string
  cancha: { nombre: string }
  sede: string | null
  equipoLocal: ReferenciaPublica
  equipoVisitante: ReferenciaPublica
  estado: EstadoPartidoPublico
  /** Solo si el partido está `FINALIZADO` con resultado oficial. */
  resultado: ResultadoCalendario | null
}

/**
 * Equipo que descansa en la jornada (RF-037): el `id` es del emparejamiento, no de un partido, y el
 * equipo viene en `equipoLocal` [PROPUESTA] (DEC-276).
 */
export type DescansoCalendario = {
  id: string
  descanso: true
  inicio: null
  cancha: null
  sede: null
  equipoLocal: ReferenciaPublica
  equipoVisitante: null
  estado: null
  resultado: null
}

export type PartidoCalendario = PartidoJugadoCalendario | DescansoCalendario

export type JornadaCalendario = {
  id: string
  numero: number
  faseFinal: boolean
  /** Primer y último día de la jornada en la zona de la liga; `null` si no tiene ninguno. */
  fechaInicio: string | null
  fechaFin: string | null
  /** Los partidos por `inicio` y, al final, los descansos. Puede venir vacía. */
  partidos: PartidoCalendario[]
}

/** `GET /publico/calendario?grupoId=` (DEC-276): jornadas `PUBLICADO`, primero la fase regular. */
export type CalendarioPublico = {
  grupo: ReferenciaPublica & { categoria: ReferenciaPublica }
  jornadas: JornadaCalendario[]
}

/** Elemento de `GET /publico/comunicados` (DEC-277): `resumen` en lugar del cuerpo. */
export type ComunicadoResumen = {
  id: string
  titulo: string
  resumen: string
  publicadoEn: string | null
}

/** `GET /publico/comunicados/{id}` (DEC-277): el cuerpo completo, en texto plano. */
export type ComunicadoPublico = {
  id: string
  titulo: string
  cuerpo: string
  publicadoEn: string | null
}

/**
 * Sanción vigente y publicada (DEC-278). Nunca trae CURP, folio, expediente ni monto (RNF-012).
 * `equipo` y `categoria` son `null` en una sanción a un club.
 */
export type SancionPublica = {
  id: string
  tipo: TipoSancion
  sujeto: SujetoSancion
  /** Nombre del equipo o club, o del jugador con consentimiento; si no, «Jugador (dato reservado)». */
  sancionado: string
  equipo: ReferenciaPublica | null
  categoria: ReferenciaPublica | null
  /** Solo en una suspensión por partidos. */
  partidos: number | null
  partidosCumplidos: number | null
  vigenteDesde: string
  vigenteHasta: string | null
  articulo: { numero: string; descripcion: string } | null
}

/** `GET /publico/equipos` (DEC-279): sin directiva, jugadores, estado ni folio. */
export type EquipoPublico = {
  id: string
  nombre: string
  club: ReferenciaPublica
  categoria: ReferenciaPublica
  grupo: ReferenciaPublica
}

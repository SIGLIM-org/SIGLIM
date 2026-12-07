import type { EfectoSancion, SujetoSancion, TipoSancion } from '@/features/disciplina/tipos'

/** DTO de expedientes y sanciones: los mismos nombres del contrato (convenciones de API §6.9, H-27.2). */

export type EstadoExpediente = 'ABIERTO' | 'EN_REVISION' | 'RESUELTO' | 'EN_RECURSO' | 'CERRADO'

export type OrigenExpediente = 'INCIDENCIA' | 'AUTOMATICO' | 'MANUAL'

export type EstadoSancion = 'VIGENTE' | 'CUMPLIDA' | 'REVOCADA'

/** Lo que la sesión puede hacer en el estado actual; no autoriza nada (el backend vuelve a validar). */
export type AccionExpediente = 'INICIAR_REVISION' | 'RESOLVER'

/** Entidad con su nombre; el de una persona es `null` si la sesión no puede verla (RNF-012). */
export type Referencia = { id: string; nombre: string | null }

export type TipoIncidenciaExpediente = { id: number; codigo: string; nombre: string }

/** Persona o equipo involucrado en la incidencia (RF-058): uno de los dos identificadores viene lleno. */
export type Involucrado = { personaId: string | null; equipoId: string | null; nombre: string | null }

export type PartidoExpediente = {
  id: string
  inicio: string
  local: Referencia
  visitante: Referencia
}

export type IncidenciaExpediente = {
  id: string
  cedulaId: string
  tipo: TipoIncidenciaExpediente
  minuto: number | null
  descripcion: string
}

export type ArticuloCitado = { id: string; numero: string; descripcion: string }

/** Lo que la sesión puede hacer con la sanción; `PUBLICAR` solo si está vigente y sin publicar (DEC-288). */
export type AccionSancion = 'PUBLICAR'

/** Equipo, club y categoría de la sanción con la regla de `v_publica_sanciones` (DEC-278). */
export type ContextoSancion = {
  equipo: Referencia | null
  club: Referencia | null
  categoria: Referencia | null
}

export type Sancion = {
  id: string
  tipo: TipoSancion
  sujeto: SujetoSancion
  efecto: EfectoSancion
  persona: Referencia | null
  equipo: Referencia | null
  club: Referencia | null
  partidos: number | null
  partidosCumplidos: number
  puntos: number | null
  monto: number | null
  /** Día `AAAA-MM-DD`. */
  vigenteDesde: string
  vigenteHasta: string | null
  estado: EstadoSancion
  expediente: { id: string; folio: string }
  articulo: ArticuloCitado | null
  /** Instante de la publicación en el portal; `null` si no está publicada (RF-068). */
  publicadaEn: string | null
  contexto: ContextoSancion
  acciones: AccionSancion[]
}

/** Filtros de `GET /sanciones` (§6.9, B-20.1); `tamano` de 1 a 100. */
export type FiltroSanciones = {
  vigente?: boolean
  sujeto?: SujetoSancion
  publicada?: boolean
  categoriaId?: string
  clubId?: string
  pagina?: number
  tamano?: number
}

export type Resolucion = {
  id: string
  instancia: 'PRIMERA' | 'RECURSO'
  articulo: ArticuloCitado | null
  fundamentos: string
  sinSancion: boolean
  resueltaEn: string
  sanciones: Sancion[]
}

/** Fila de `GET /expedientes` (F-30). */
export type ExpedienteResumen = {
  id: string
  folio: string
  origen: OrigenExpediente
  estado: EstadoExpediente
  abiertoEn: string
  temporada: Referencia
  incidencia: { tipo: TipoIncidenciaExpediente; minuto: number | null } | null
  partido: PartidoExpediente | null
  involucrados: Involucrado[]
}

/** `GET /expedientes/{id}` (F-30, F-31). */
export type Expediente = {
  id: string
  folio: string
  origen: OrigenExpediente
  estado: EstadoExpediente
  descripcion: string | null
  abiertoEn: string
  temporada: Referencia
  incidencia: IncidenciaExpediente | null
  partido: PartidoExpediente | null
  involucrados: Involucrado[]
  resoluciones: Resolucion[]
  acciones: AccionExpediente[]
}

export type FiltroExpedientes = {
  estado?: EstadoExpediente
  temporadaId?: string
  pagina?: number
  tamano?: number
}

export type SancionPeticion = {
  tipo?: TipoSancion
  sujeto?: SujetoSancion
  personaId?: string
  equipoId?: string
  partidos?: number
  puntos?: number
  monto?: number
  vigenteDesde?: string
  vigenteHasta?: string
}

/** Cuerpo de `POST /expedientes/{id}/resoluciones` (RF-062, RF-063). */
export type ResolverExpedientePeticion = {
  articuloId?: string
  fundamentos: string
  sinSancion: boolean
  sanciones: SancionPeticion[]
}

/** Evidencia de `GET /expedientes/{id}/evidencias` (B-18.1, RF-059): nunca trae datos de S3. */
export type Evidencia = {
  id: string
  expedienteId: string
  /** Detectado por la firma del archivo: `image/jpeg`, `image/png`, `image/webp` o `application/pdf`. */
  tipoMime: string
  tamanoBytes: number
  cargadoPor: { id: string; nombre: string | null }
  cargadoEn: string
}

/** `GET /expedientes/{id}/evidencias/{evidenciaId}/enlace`: URL prefirmada de 60 s que nunca se guarda (RNF-018). */
export type EnlaceEvidencia = {
  url: string
  expiraEn: string
}

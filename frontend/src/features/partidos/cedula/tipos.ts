/** DTO de la cédula: los mismos nombres del contrato (convenciones de API §6.8, H-16.1 a H-16.3). */

import type { EstadoPartido } from '@/features/programacion/tipos'
import type { Referencia } from '@/features/temporadas/tipos'

export type EstadoCedula = 'EN_CAPTURA' | 'PENDIENTE_VALIDACION' | 'DEVUELTA' | 'APROBADA'

export type TipoEvento = 'GOL' | 'AUTOGOL' | 'TARJETA_AMARILLA' | 'TARJETA_ROJA' | 'SUSTITUCION'

export type JugadorAlineado = {
  /** Fila de `alineaciones`; es el `alineacionId` de los eventos. */
  id: string
  registroJugadorId: string
  /** Persona del registro: así se nombra al jugador como involucrado de una incidencia. */
  personaId: string
  nombre: string
  equipoId: string
  numeroPlayera: number | null
  titular: boolean
  categoriaSuperior: boolean
}

export type EventoCedula = {
  id: string
  tipo: TipoEvento
  minuto: number | null
  equipoId: string
  jugador: Referencia
  entra: Referencia | null
  observaciones: string | null
}

export type TipoIncidencia = { id: number; nombre: string; abreExpediente: boolean }

export type Incidencia = {
  id: string
  tipo: TipoIncidencia
  minuto: number | null
  descripcion: string
  involucrados: { personaId: string | null; equipoId: string | null; nombre: string | null }[]
}

export type Cedula = {
  id: string
  partido: {
    id: string
    equipoLocal: Referencia
    equipoVisitante: Referencia
    inicio: string
    estado: EstadoPartido
  }
  estado: EstadoCedula
  capturista: Referencia | null
  marcador: {
    golesLocal: number | null
    golesVisitante: number | null
    penalesLocal: number | null
    penalesVisitante: number | null
    noPresentado: Referencia | null
    porDefault: boolean
    /** El marcador por default sale de parámetros de demostración: se rotula «No oficial». */
    valorDemo: boolean
  }
  alineaciones: JugadorAlineado[]
  eventos: EventoCedula[]
  incidencias: Incidencia[]
  observaciones: string | null
  enviadaEn: string | null
  plazoVenceEn: string | null
  /** Lo que el árbitro pidió corregir; el reenvío las borra (DEC-225). */
  devueltaObservaciones: string | null
  /** Plazo efectivo vencido de la ronda de validación actual (DEC-224, DEC-228). */
  plazoVencido: boolean
  /** `nombre` va `null` si la sesión no puede ver ese perfil. */
  aprobadaPor: Referencia | null
  aprobadaEn: string | null
  aprobadaPorComision: boolean
}

/** `GET /cedulas/{id}/jugadores` (DEC-172): candidato a la alineación con su elegibilidad. */
export type JugadorDisponible = {
  registroJugadorId: string
  nombre: string
  /** Equipo del partido con el que jugaría. */
  equipoId: string
  equipoRegistro: Referencia
  categoriaSuperior: boolean
  elegible: boolean
  causa: { codigo: string; mensaje: string } | null
}

export type GuardarAlineacionesPeticion = {
  jugadores: { registroJugadorId: string; equipoId: string; numeroPlayera: number | null; titular: boolean }[]
}

export type GuardarMarcadorPeticion = {
  golesLocal?: number
  golesVisitante?: number
  penalesLocal?: number
  penalesVisitante?: number
  noPresentadoEquipoId?: string
}

export type RegistrarEventoPeticion = {
  tipo: TipoEvento
  minuto?: number
  alineacionId: string
  alineacionEntraId?: string
}

export type RegistrarIncidenciaPeticion = {
  tipoIncidenciaId: number
  minuto?: number
  descripcion: string
  involucrados: ({ personaId: string } | { equipoId: string })[]
}

/** Extensión `faltantes` del `422 VAL-020` (DEC-170). */
export type Faltante = { campo: string; mensaje: string }

/** Lo que la sesión puede hacer ahora con una cédula, calculado por el backend (DEC-222). */
export type AccionCedula = 'APROBAR' | 'DEVOLVER' | 'APROBAR_VENCIDA' | 'REABRIR'

/** Fila de `GET /cedulas` (§6.8, DEC-222): sin alineaciones ni eventos. */
export type CedulaBandeja = {
  id: string
  estado: EstadoCedula
  partido: {
    id: string
    inicio: string
    estado: EstadoPartido
    cancha: Referencia
    categoria: Referencia
    grupo: Referencia
    jornada: { id: string; numero: number }
    equipoLocal: Referencia
    equipoVisitante: Referencia
  }
  marcador: {
    golesLocal: number | null
    golesVisitante: number | null
    penalesLocal: number | null
    penalesVisitante: number | null
    porDefault: boolean
  }
  enviadaEn: string | null
  plazoVenceEn: string | null
  plazoVencido: boolean
  /** `nombre` va `null` si la sesión no puede ver ese perfil (árbitro con ámbito PROPIO). */
  capturista: { id: string; nombre: string | null } | null
  acciones: AccionCedula[]
}

/** Filtros de `GET /cedulas`; `pagina` empieza en 0 y `tamano` va de 1 a 100. */
export type FiltroBandeja = {
  estado?: EstadoCedula
  plazoVencido?: boolean
  pagina?: number
  tamano?: number
}

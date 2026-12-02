import type { Expediente, ExpedienteResumen, Sancion } from '@/features/disciplina/expedientes/tipos'
import type { Articulo } from '@/features/disciplina/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import type { Pagina } from '@/lib/api/tipos'

/** Datos de ejemplo de las pruebas de F-30 y F-31 (no son datos reales de la Liga). */

export const partido = {
  id: 'pa1',
  inicio: '2035-09-07T10:00:00-06:00',
  local: { id: 'e1', nombre: 'Halcones Primera' },
  visitante: { id: 'e2', nombre: 'Toros Primera' },
}

export function resumen(id: string, cambios: Partial<ExpedienteResumen> = {}): ExpedienteResumen {
  return {
    id,
    folio: `EXP-2035-000${id.slice(1)}`,
    origen: 'INCIDENCIA',
    estado: 'ABIERTO',
    abiertoEn: '2035-09-07T12:00:00-06:00',
    temporada: { id: 't1', nombre: 'Temporada 2035' },
    incidencia: { tipo: { id: 2, codigo: 'EXPULSION', nombre: 'Expulsión' }, minuto: 75 },
    partido,
    involucrados: [
      { personaId: 'p1', equipoId: null, nombre: 'Miguel Pantoja' },
      { personaId: null, equipoId: 'e2', nombre: 'Toros Primera' },
    ],
    ...cambios,
  }
}

export function expediente(cambios: Partial<Expediente> = {}): Expediente {
  return {
    id: 'x1',
    folio: 'EXP-2035-0001',
    origen: 'INCIDENCIA',
    estado: 'EN_REVISION',
    descripcion: 'Agresión a un rival después de la jugada',
    abiertoEn: '2035-09-07T12:00:00-06:00',
    temporada: { id: 't1', nombre: 'Temporada 2035' },
    incidencia: {
      id: 'i1',
      cedulaId: 'c1',
      tipo: { id: 2, codigo: 'EXPULSION', nombre: 'Expulsión' },
      minuto: 75,
      descripcion: 'Agresión a un rival después de la jugada',
    },
    partido,
    involucrados: [
      { personaId: 'p1', equipoId: null, nombre: 'Miguel Pantoja' },
      { personaId: null, equipoId: 'e2', nombre: 'Toros Primera' },
    ],
    resoluciones: [],
    acciones: ['RESOLVER'],
    ...cambios,
  }
}

/** Suspensión vigente de un jugador, sin publicar y publicable por la sesión (B-20.2). */
export function sancion(cambios: Partial<Sancion> = {}): Sancion {
  return {
    id: 's1',
    tipo: 'SUSPENSION_PARTIDOS',
    sujeto: 'JUGADOR',
    efecto: 'HACIA_ADELANTE',
    persona: { id: 'p1', nombre: 'Miguel Pantoja' },
    equipo: null,
    club: null,
    partidos: 3,
    partidosCumplidos: 1,
    puntos: null,
    monto: null,
    vigenteDesde: '2035-09-09',
    vigenteHasta: null,
    estado: 'VIGENTE',
    expediente: { id: 'x1', folio: 'EXP-2035-0001' },
    articulo: { id: 'a1', numero: '48', descripcion: 'Juego brusco grave' },
    publicadaEn: null,
    contexto: {
      equipo: { id: 'e1', nombre: 'Halcones Primera' },
      club: { id: 'c1', nombre: 'Club Halcones' },
      categoria: { id: 'k1', nombre: 'Libre Primera' },
    },
    acciones: ['PUBLICAR'],
    ...cambios,
  }
}

export function articulo(cambios: Partial<Articulo> = {}): Articulo {
  return {
    id: 'a1',
    numero: '48',
    descripcion: 'Juego brusco grave',
    tipoSancion: 'SUSPENSION_PARTIDOS',
    sujeto: 'JUGADOR',
    efecto: 'HACIA_ADELANTE',
    aplicacionAutomatica: false,
    partidosSuspension: 3,
    puntos: null,
    montoMulta: null,
    otorgaDefaultRestantes: true,
    activo: true,
    esDemo: true,
    ...cambios,
  }
}

export const pagina = <T,>(contenido: T[], totalElementos = contenido.length): Pagina<T> => ({
  contenido,
  pagina: 0,
  tamano: 20,
  totalElementos,
  totalPaginas: totalElementos ? Math.ceil(totalElementos / 20) : 0,
})

export function permisos(...codigos: string[]): Permiso[] {
  return codigos.map((codigo) => ({ codigo, modulo: 'M-09', ambito: 'LIGA', clubId: null }))
}

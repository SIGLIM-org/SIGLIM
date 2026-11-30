import { useMemo } from 'react'
import { useProgramacionPublica, useResultadosPublicos } from '@/features/portal/api'
import type { ReferenciaPublica } from '@/features/portal/tipos'

type Rango = { desde?: string; hasta?: string }

type Opciones = {
  /** Mientras no hay temporada publicada no se consulta nada (DEC-257). */
  enabled?: boolean
}

const comparador = new Intl.Collator('es-MX', { sensitivity: 'base' })

/** Equipos únicos, como local o visitante, ordenados por nombre. */
export function equiposUnicos(
  elementos: { equipoLocal: ReferenciaPublica; equipoVisitante: ReferenciaPublica }[],
): ReferenciaPublica[] {
  const porId = new Map<string, ReferenciaPublica>()

  for (const { equipoLocal, equipoVisitante } of elementos) {
    porId.set(equipoLocal.id, equipoLocal)
    porId.set(equipoVisitante.id, equipoVisitante)
  }

  return [...porId.values()].sort((a, b) => comparador.compare(a.nombre, b.nombre))
}

/**
 * Opciones del filtro de equipo [PROPUESTA] (DEC-254): los equipos que aparecen en la consulta del
 * mismo rango, categoría y grupo **sin** filtrar por equipo, porque no hay un endpoint público de
 * equipos hasta B-26.1. Sin equipo elegido, la clave es la misma que la de la lista y se reutiliza la
 * consulta en caché; con equipo elegido, se hace una segunda consulta sin él.
 *
 * Refs: H-19.2, RF-089, DEC-254
 */
export function useOpcionesEquipo(
  rango: Rango,
  categoriaId: string | undefined,
  grupoId: string | undefined,
  tipo: 'programacion' | 'resultados',
  { enabled = true }: Opciones = {},
) {
  const filtro = { ...rango, categoriaId, grupoId }
  const programacion = useProgramacionPublica(filtro, {
    enabled: enabled && tipo === 'programacion',
  })
  const resultados = useResultadosPublicos(filtro, {
    enabled: enabled && tipo === 'resultados',
  })

  const partidos = programacion.data?.partidos
  const marcadores = resultados.data?.resultados
  const equipos = useMemo(
    () => equiposUnicos((tipo === 'programacion' ? partidos : marcadores) ?? []),
    [tipo, partidos, marcadores],
  )

  return {
    equipos,
    cargando: tipo === 'programacion' ? programacion.isPending : resultados.isPending,
  }
}

import { useMemo } from 'react'
import { useEquiposPublicos } from '@/features/portal/api'
import type { ReferenciaPublica } from '@/features/portal/tipos'

type Opciones = {
  /** Mientras no hay temporada publicada no se consulta nada (DEC-257). */
  enabled?: boolean
}

const comparador = new Intl.Collator('es-MX', { sensitivity: 'base' })

/**
 * Opciones del filtro de equipo (DEC-284, modifica DEC-254): los equipos de `GET /publico/equipos`
 * acotados por la categoría y el grupo elegidos; sin categoría, todos los de la temporada vigente.
 * Ya no dependen del rango ni de la programación o los resultados consultados, así que un equipo sin
 * partidos en la semana también se puede elegir. Se ordenan por nombre y sin repetir.
 *
 * Refs: H-19.2, B-26.2, RF-088, RF-089, DEC-254, DEC-279, DEC-284
 */
export function useOpcionesEquipo(
  categoriaId: string | undefined,
  grupoId: string | undefined,
  { enabled = true }: Opciones = {},
) {
  const consulta = useEquiposPublicos({ categoriaId, grupoId }, { enabled })
  const datos = consulta.data

  const equipos = useMemo(() => {
    const porId = new Map<string, ReferenciaPublica>()
    for (const { id, nombre } of datos ?? []) {
      porId.set(id, { id, nombre })
    }

    return [...porId.values()].sort((a, b) => comparador.compare(a.nombre, b.nombre))
  }, [datos])

  return { equipos, cargando: consulta.isPending }
}

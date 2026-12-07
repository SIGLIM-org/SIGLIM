import { useMemo } from 'react'
import { useSearchParams } from 'react-router'
import { useCategoriasTemporada, useTemporadas } from '@/features/temporadas/api'
import type { Temporada } from '@/features/temporadas/tipos'

/** La temporada activa o, si no hay, la más reciente de la lista. */
function temporadaInicial(temporadas: readonly Temporada[]): string {
  return (temporadas.find(({ estado }) => estado === 'ACTIVA') ?? temporadas[0])?.id ?? ''
}

/**
 * Temporada y grupo elegidos en la URL (`?temporada=&grupo=`), como en F-29 (DEC-270) y B-05 (DEC-303).
 * Sin parámetros se toman la temporada activa (o la más reciente) y su primer grupo. Cambiar de temporada
 * olvida el grupo; cambiar de grupo conserva la temporada.
 */
export function useGrupoEnUrl() {
  const [url, setUrl] = useSearchParams()
  const temporadas = useTemporadas(0, 100)
  const listaTemporadas = useMemo(() => temporadas.data?.contenido ?? [], [temporadas.data])
  const temporadaId = url.get('temporada') || temporadaInicial(listaTemporadas)
  const categorias = useCategoriasTemporada(temporadaId)
  const grupos = useMemo(
    () => (categorias.data ?? []).flatMap((categoria) => categoria.grupos.map((grupo) => ({ ...grupo, categoria }))),
    [categorias.data],
  )
  const grupoId = url.get('grupo') || grupos[0]?.id || ''

  return {
    temporadas,
    listaTemporadas,
    temporadaId,
    categorias,
    grupos,
    grupoId,
    elegirTemporada: (temporada: string) => setUrl(new URLSearchParams({ temporada })),
    elegirGrupo: (grupo: string) => setUrl(new URLSearchParams({ temporada: temporadaId, grupo })),
  }
}

export type SeleccionGrupo = ReturnType<typeof useGrupoEnUrl>

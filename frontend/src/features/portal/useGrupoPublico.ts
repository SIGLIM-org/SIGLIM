import { useCallback, useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import type { UseQueryResult } from '@tanstack/react-query'
import { esUuid } from '@/features/portal/filtros'
import type { CategoriaPublica, TemporadaPublica } from '@/features/portal/tipos'
import { esNoEncontrado } from '@/lib/api/errores'

/** Consulta por grupo del portal (`useTablaPublica`, `useCalendarioPublico`). */
type ConsultaPorGrupo<T> = (
  grupoId: string | undefined,
  opciones: { enabled?: boolean },
) => UseQueryResult<T, unknown>

/** Primer grupo de la lista de categorías que no se sabe que dejó de ser público. */
function primerGrupo(categorias: (CategoriaPublica | undefined)[], descartados: string[]) {
  for (const categoria of categorias) {
    const grupo = categoria?.grupos.find(({ id }) => !descartados.includes(id))
    if (grupo) {
      return grupo.id
    }
  }

  return undefined
}

/**
 * Categoría y grupo elegidos en las páginas por grupo del portal (tabla y calendario). Por omisión,
 * la primera categoría por orden y su primer grupo; el grupo va en `?grupo=<id>` y se escribe con
 * `replace` (DEC-252, DEC-256). Un grupo que la consulta responde con 404 (ya no es público) o un
 * enlace a un grupo que no está en la temporada se cambia por el primero de su categoría con un aviso.
 * Una categoría sin grupos queda elegida sin grupo y sin consulta.
 *
 * `useConsulta` es el hook de la página; se llama siempre, habilitado solo con temporada y grupo.
 *
 * Refs: H-19.2, B-26.2, RF-084, RF-085, DEC-252, DEC-256, DEC-281
 */
export function useGrupoPublico<T>(
  temporada: TemporadaPublica | undefined,
  useConsulta: ConsultaPorGrupo<T>,
) {
  const [parametros, setParametros] = useSearchParams()
  const [categoriaSinGrupos, setCategoriaSinGrupos] = useState<string>()
  const [descartados, setDescartados] = useState<string[]>([])
  const [avisoGrupo, setAvisoGrupo] = useState(false)

  const categorias = temporada?.categorias ?? []
  const categoriaDe = (grupoId?: string) =>
    categorias.find(({ grupos }) => grupos.some(({ id }) => id === grupoId))

  const parametroGrupo = parametros.get('grupo')
  const grupoUrl = esUuid(parametroGrupo) ? parametroGrupo : undefined
  const grupoUrlValido =
    grupoUrl && categoriaDe(grupoUrl) && !descartados.includes(grupoUrl) ? grupoUrl : undefined
  const grupoId = categoriaSinGrupos
    ? undefined
    : (grupoUrlValido ?? primerGrupo([categoriaDe(grupoUrl), categorias[0]], descartados))
  const categoria = categoriaSinGrupos
    ? categorias.find(({ id }) => id === categoriaSinGrupos)
    : (categoriaDe(grupoId) ?? categorias[0])

  const consulta = useConsulta(grupoId, { enabled: Boolean(temporada) })
  const grupoNoPublico = consulta.isError && esNoEncontrado(consulta.error)

  const elegirGrupo = useCallback(
    (nuevo: string | undefined) => {
      setParametros(
        (actuales) => {
          const siguientes = new URLSearchParams(actuales)
          if (nuevo) {
            siguientes.set('grupo', nuevo)
          } else {
            siguientes.delete('grupo')
          }
          return siguientes
        },
        { replace: true },
      )
    },
    [setParametros],
  )

  /* Un grupo que respondió 404 ya no es público: se descarta y se elige otro. */
  useEffect(() => {
    if (grupoNoPublico && grupoId && !descartados.includes(grupoId)) {
      setDescartados((actuales) => [...actuales, grupoId])
    }
  }, [grupoNoPublico, grupoId, descartados])

  /* Si la URL pide un grupo que no se puede mostrar, se reemplaza por el que se muestra y se avisa. */
  const hayTemporada = Boolean(temporada)
  useEffect(() => {
    if (hayTemporada && grupoUrl && grupoId && grupoUrl !== grupoId) {
      setAvisoGrupo(true)
      elegirGrupo(grupoId)
    }
  }, [hayTemporada, grupoUrl, grupoId, elegirGrupo])

  const alCambiarCategoria = (idCategoria: string) => {
    const elegida = categorias.find(({ id }) => id === idCategoria)
    setAvisoGrupo(false)

    if (elegida?.grupos.length) {
      setCategoriaSinGrupos(undefined)
      elegirGrupo(elegida.grupos[0].id)
    } else {
      setCategoriaSinGrupos(idCategoria)
      elegirGrupo(undefined)
    }
  }

  const alCambiarGrupo = (idGrupo: string) => {
    setAvisoGrupo(false)
    elegirGrupo(idGrupo)
  }

  return {
    categorias,
    categoria,
    grupoId,
    consulta,
    /** La consulta aún no tiene datos o espera a que se elija otro grupo tras un 404. */
    cargando: consulta.isPending || (grupoNoPublico && !descartados.includes(grupoId ?? '')),
    avisoGrupo,
    alCambiarCategoria,
    alCambiarGrupo,
  }
}

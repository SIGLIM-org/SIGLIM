import { useId } from 'react'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import type { SeleccionGrupo } from '@/features/temporadas/useGrupoEnUrl'

type Props = {
  seleccion: SeleccionGrupo
  /** Se llama antes de cambiar la temporada o el grupo, p. ej. para olvidar una jornada elegida. */
  alCambiar?: () => void
}

/**
 * Selectores «Temporada» y «Categoría y grupo» de las pantallas por grupo (F-29, B-05). El grupo se rotula
 * «Categoría · Grupo X» y se agrupa por categoría.
 */
export function SelectorGrupoTemporada({ seleccion, alCambiar }: Props) {
  const id = useId()
  const { listaTemporadas, temporadaId, categorias, grupos, grupoId } = seleccion

  return (
    <section aria-label="Grupo" className="grid gap-3 rounded-lg border border-border bg-surface p-4 sm:grid-cols-2">
      <CampoSeleccion
        id={`${id}-temporada`}
        etiqueta="Temporada"
        value={temporadaId}
        onChange={(evento) => {
          alCambiar?.()
          seleccion.elegirTemporada(evento.target.value)
        }}
      >
        {listaTemporadas.map((temporada) => (
          <option key={temporada.id} value={temporada.id}>
            {temporada.nombre}
            {temporada.estado === 'ACTIVA' ? ' (activa)' : ''}
          </option>
        ))}
      </CampoSeleccion>
      <CampoSeleccion
        id={`${id}-grupo`}
        etiqueta="Categoría y grupo"
        value={grupoId}
        disabled={categorias.isPending || grupos.length === 0}
        error={categorias.isError ? 'No se pudieron cargar los grupos de la temporada.' : undefined}
        onChange={(evento) => {
          alCambiar?.()
          seleccion.elegirGrupo(evento.target.value)
        }}
      >
        {categorias.isPending && <option value="">Cargando grupos…</option>}
        {!categorias.isPending && grupos.length === 0 && <option value="">Sin grupos</option>}
        {(categorias.data ?? []).map((categoria) => (
          <optgroup key={categoria.id} label={categoria.categoria.nombre}>
            {categoria.grupos.map((grupo) => (
              <option key={grupo.id} value={grupo.id}>
                {categoria.categoria.nombre} · Grupo {grupo.nombre}
              </option>
            ))}
          </optgroup>
        ))}
      </CampoSeleccion>
    </section>
  )
}

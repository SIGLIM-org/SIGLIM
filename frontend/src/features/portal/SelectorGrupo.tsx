import { useId } from 'react'
import { Info } from 'lucide-react'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { nombreGrupo } from '@/features/portal/formato'
import type { CategoriaPublica } from '@/features/portal/tipos'

type Props = {
  categorias: CategoriaPublica[]
  categoria: CategoriaPublica | undefined
  grupoId: string | undefined
  /** El grupo pedido no estaba disponible y se muestra otro (`useGrupoPublico`). */
  avisoGrupo: boolean
  onCategoria: (categoriaId: string) => void
  onGrupo: (grupoId: string) => void
}

/**
 * Elección de categoría y grupo de las páginas por grupo del portal (tabla y calendario), con el
 * aviso de grupo no disponible. Siempre hay un grupo elegido, salvo en una categoría sin grupos.
 *
 * Refs: H-19.2, B-26.2, F-04, UI-020, RF-084, RF-085, DEC-256, DEC-281
 */
export function SelectorGrupo({
  categorias,
  categoria,
  grupoId,
  avisoGrupo,
  onCategoria,
  onGrupo,
}: Props) {
  const id = useId()

  return (
    <>
      <section
        aria-label="Elegir categoría y grupo"
        className="mt-6 grid gap-4 rounded-lg border border-border bg-surface p-4 sm:grid-cols-2"
      >
        <CampoSeleccion
          id={`${id}-categoria`}
          etiqueta="Categoría"
          value={categoria?.id ?? ''}
          onChange={(evento) => onCategoria(evento.target.value)}
        >
          {categorias.map((opcion) => (
            <option key={opcion.id} value={opcion.id}>
              {opcion.nombre}
            </option>
          ))}
        </CampoSeleccion>

        <CampoSeleccion
          id={`${id}-grupo`}
          etiqueta="Grupo"
          value={grupoId ?? ''}
          disabled={!categoria?.grupos.length}
          onChange={(evento) => onGrupo(evento.target.value)}
        >
          {!categoria?.grupos.length && <option value="">Sin grupos</option>}
          {categoria?.grupos.map((opcion) => (
            <option key={opcion.id} value={opcion.id}>
              {nombreGrupo(opcion.nombre)}
            </option>
          ))}
        </CampoSeleccion>
      </section>

      {avisoGrupo && (
        <p
          role="status"
          className="mt-4 flex items-start gap-2 rounded-lg border border-info/30 bg-info/8 p-3 text-body-md text-info-strong"
        >
          <Info aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          Ese grupo no está disponible; se muestra el primero de la categoría.
        </p>
      )}
    </>
  )
}

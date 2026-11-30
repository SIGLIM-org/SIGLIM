import { useId, useState } from 'react'
import { ChevronDown, RotateCcw, SlidersHorizontal, X } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { contarFiltros, type FiltrosEquipo } from '@/features/portal/filtros'
import { nombreGrupo } from '@/features/portal/formato'
import type { CategoriaPublica, ReferenciaPublica } from '@/features/portal/tipos'

type Props = {
  /** Categorías y grupos de la temporada publicada. */
  categorias: CategoriaPublica[]
  /** Equipos de la consulta sin filtrar por equipo (`useOpcionesEquipo`). */
  equipos: ReferenciaPublica[]
  filtros: FiltrosEquipo
  /** Se aplica al cambiar; cambiar la categoría la página la traduce en limpiar grupo y equipo. */
  onCambiar: (filtro: keyof FiltrosEquipo, valor: string | undefined) => void
  onLimpiar: () => void
}

type Chip = { filtro: keyof FiltrosEquipo; texto: string }

/**
 * Filtros de categoría, grupo y equipo del portal (DEC-254). Se aplican al cambiar; el grupo se
 * habilita al elegir categoría. En pantallas pequeñas el panel se abre con el botón «Filtros», que
 * cuenta los activos, y los filtros activos se muestran como chips que se pueden quitar, sin hoja
 * inferior (F-02).
 *
 * Refs: H-19.2, F-01, F-02, F-03, UI-020, RF-089, DEC-254
 */
export function FiltrosPortal({ categorias, equipos, filtros, onCambiar, onLimpiar }: Props) {
  const id = useId()
  const [abierto, setAbierto] = useState(false)
  const categoria = categorias.find(({ id: idCategoria }) => idCategoria === filtros.categoriaId)
  const grupo = categoria?.grupos.find(({ id: idGrupo }) => idGrupo === filtros.grupoId)
  const equipo = equipos.find(({ id: idEquipo }) => idEquipo === filtros.equipoId)
  const activos = contarFiltros(filtros)
  const idPanel = `${id}-panel`

  const chips: Chip[] = [
    categoria && { filtro: 'categoriaId' as const, texto: categoria.nombre },
    grupo && { filtro: 'grupoId' as const, texto: nombreGrupo(grupo.nombre) },
    filtros.equipoId && {
      filtro: 'equipoId' as const,
      texto: equipo?.nombre ?? 'Equipo elegido',
    },
  ].filter((chip): chip is Chip => Boolean(chip))

  const valor = (texto: string) => (texto === '' ? undefined : texto)

  return (
    <section aria-label="Filtros de consulta" className="mt-6">
      <div className="flex flex-wrap items-center gap-2 lg:hidden">
        <button
          type="button"
          aria-expanded={abierto}
          aria-controls={idPanel}
          onClick={() => setAbierto((actual) => !actual)}
          className="inline-flex min-h-11 items-center gap-2 rounded-md border border-border bg-surface px-4 text-label-md text-text-main transition-colors hover:bg-background"
        >
          <SlidersHorizontal aria-hidden="true" className="size-4" />
          Filtros
          {activos > 0 && (
            <span className="grid min-w-5 place-items-center rounded-md bg-primary px-1.5 font-mono text-label-sm text-on-primary">
              {activos}
              <span className="sr-only"> activos</span>
            </span>
          )}
          <ChevronDown
            aria-hidden="true"
            className={`size-4 transition-transform motion-reduce:transition-none ${abierto ? 'rotate-180' : ''}`}
          />
        </button>

        {chips.length > 0 && (
          <ul aria-label="Filtros activos" className="flex flex-wrap gap-2">
            {chips.map((chip) => (
              <li key={chip.filtro}>
                <button
                  type="button"
                  aria-label={`Quitar filtro ${chip.texto}`}
                  onClick={() => onCambiar(chip.filtro, undefined)}
                  className="inline-flex min-h-11 items-center gap-1.5 rounded-md border border-border bg-surface px-3 text-label-md text-text-main transition-colors hover:bg-background"
                >
                  {chip.texto}
                  <X aria-hidden="true" className="size-4 text-text-muted" />
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>

      <div
        id={idPanel}
        className={`${abierto ? 'grid' : 'hidden'} mt-3 gap-4 rounded-lg border border-border bg-surface p-4 sm:grid-cols-2 lg:mt-0 lg:grid lg:grid-cols-[1fr_1fr_1fr_auto] lg:items-start`}
      >
        <CampoSeleccion
          id={`${id}-categoria`}
          etiqueta="Categoría"
          value={filtros.categoriaId ?? ''}
          onChange={(evento) => onCambiar('categoriaId', valor(evento.target.value))}
        >
          <option value="">Todas las categorías</option>
          {categorias.map((opcion) => (
            <option key={opcion.id} value={opcion.id}>
              {opcion.nombre}
            </option>
          ))}
        </CampoSeleccion>

        <CampoSeleccion
          id={`${id}-grupo`}
          etiqueta="Grupo"
          value={filtros.grupoId ?? ''}
          disabled={!categoria}
          ayuda={categoria ? undefined : 'Elige una categoría para ver sus grupos.'}
          onChange={(evento) => onCambiar('grupoId', valor(evento.target.value))}
        >
          <option value="">Todos los grupos</option>
          {categoria?.grupos.map((opcion) => (
            <option key={opcion.id} value={opcion.id}>
              {nombreGrupo(opcion.nombre)}
            </option>
          ))}
        </CampoSeleccion>

        <CampoSeleccion
          id={`${id}-equipo`}
          etiqueta="Equipo"
          value={filtros.equipoId ?? ''}
          onChange={(evento) => onCambiar('equipoId', valor(evento.target.value))}
        >
          <option value="">Todos los equipos</option>
          {filtros.equipoId && !equipo && (
            <option value={filtros.equipoId}>Equipo elegido</option>
          )}
          {equipos.map((opcion) => (
            <option key={opcion.id} value={opcion.id}>
              {opcion.nombre}
            </option>
          ))}
        </CampoSeleccion>

        <Button
          variante="secundario"
          icono={RotateCcw}
          onClick={onLimpiar}
          disabled={activos === 0}
          /* El margen alinea el botón con los campos, debajo de sus etiquetas. */
          className="sm:col-span-2 lg:col-span-1 lg:mt-[1.625rem]"
        >
          Limpiar filtros
        </Button>
      </div>
    </section>
  )
}

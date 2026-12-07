import { useId } from 'react'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { PanelFiltros, type ChipFiltro } from '@/features/portal/PanelFiltros'
import type { FiltrosEquipo } from '@/features/portal/filtros'
import { nombreGrupo } from '@/features/portal/formato'
import type { CategoriaPublica, ReferenciaPublica } from '@/features/portal/tipos'

type Props = {
  /** Categorías y grupos de la temporada publicada. */
  categorias: CategoriaPublica[]
  /** Equipos de la categoría y el grupo elegidos (`useOpcionesEquipo`, DEC-284). */
  equipos: ReferenciaPublica[]
  filtros: FiltrosEquipo
  /** Se aplica al cambiar; cambiar la categoría la página la traduce en limpiar grupo y equipo. */
  onCambiar: (filtro: keyof FiltrosEquipo, valor: string | undefined) => void
  onLimpiar: () => void
}

/**
 * Filtros de categoría, grupo y equipo de la programación y los resultados (DEC-254). Se aplican al
 * cambiar; el grupo se habilita al elegir categoría. El panel, el botón «Filtros» y los chips de
 * pantallas pequeñas son los de `PanelFiltros`. Un equipo de la URL que no está en las opciones se
 * conserva como «Equipo elegido».
 *
 * Refs: H-19.2, B-26.2, F-01, F-02, F-03, UI-020, RF-089, DEC-254, DEC-284
 */
export function FiltrosPortal({ categorias, equipos, filtros, onCambiar, onLimpiar }: Props) {
  const id = useId()
  const categoria = categorias.find(({ id: idCategoria }) => idCategoria === filtros.categoriaId)
  const grupo = categoria?.grupos.find(({ id: idGrupo }) => idGrupo === filtros.grupoId)
  const equipo = equipos.find(({ id: idEquipo }) => idEquipo === filtros.equipoId)
  const quitar = (filtro: keyof FiltrosEquipo) => () => onCambiar(filtro, undefined)

  const chips: ChipFiltro[] = [
    categoria && { clave: 'categoria', texto: categoria.nombre, onQuitar: quitar('categoriaId') },
    grupo && { clave: 'grupo', texto: nombreGrupo(grupo.nombre), onQuitar: quitar('grupoId') },
    filtros.equipoId && {
      clave: 'equipo',
      texto: equipo?.nombre ?? 'Equipo elegido',
      onQuitar: quitar('equipoId'),
    },
  ].filter((chip): chip is ChipFiltro => Boolean(chip))

  const valor = (texto: string) => (texto === '' ? undefined : texto)

  return (
    <PanelFiltros chips={chips} onLimpiar={onLimpiar} columnasLg="lg:grid-cols-[1fr_1fr_1fr_auto]">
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
    </PanelFiltros>
  )
}

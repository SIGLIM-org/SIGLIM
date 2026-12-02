import { useId } from 'react'
import { Users } from 'lucide-react'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { AvisoPublicacion } from '@/features/portal/AvisoPublicacion'
import { EncabezadoPortal } from '@/features/portal/EncabezadoPortal'
import { PanelFiltros, type ChipFiltro } from '@/features/portal/PanelFiltros'
import { SinTemporada } from '@/features/portal/SinTemporada'
import { useEquiposPublicos, useTemporadaPublica } from '@/features/portal/api'
import { ajustarATemporada, useFiltrosPortal } from '@/features/portal/filtros'
import { conCantidad, nombreGrupo, nombreTemporada } from '@/features/portal/formato'
import type { EquipoPublico, ReferenciaPublica } from '@/features/portal/tipos'
import { esNoEncontrado } from '@/lib/api/errores'

type GrupoDeEquipos = { grupo: ReferenciaPublica; equipos: EquipoPublico[] }
type CategoriaDeEquipos = { categoria: ReferenciaPublica; grupos: GrupoDeEquipos[] }

/** Agrupa por categoría y luego por grupo, en el orden en que llegan (DEC-279 ya ordena). */
function agrupar(equipos: EquipoPublico[]): CategoriaDeEquipos[] {
  const categorias: CategoriaDeEquipos[] = []

  for (const equipo of equipos) {
    let categoria = categorias.find(({ categoria: { id } }) => id === equipo.categoria.id)
    if (!categoria) {
      categoria = { categoria: equipo.categoria, grupos: [] }
      categorias.push(categoria)
    }

    const grupo = categoria.grupos.find(({ grupo: { id } }) => id === equipo.grupo.id)
    if (grupo) {
      grupo.equipos.push(equipo)
    } else {
      categoria.grupos.push({ grupo: equipo.grupo, equipos: [equipo] })
    }
  }

  return categorias
}

function Directorio({ equipos }: { equipos: EquipoPublico[] }) {
  return (
    <div className="flex flex-col gap-8">
      {agrupar(equipos).map(({ categoria, grupos }) => (
        <section
          key={categoria.id}
          aria-labelledby={`categoria-${categoria.id}`}
          className="flex flex-col gap-4"
        >
          <h3
            id={`categoria-${categoria.id}`}
            className="border-b border-border pb-2 text-headline-md text-text-main"
          >
            {categoria.nombre}
          </h3>

          {grupos.map(({ grupo, equipos: delGrupo }) => (
            <section
              key={grupo.id}
              aria-labelledby={`grupo-${grupo.id}`}
              className="flex flex-col gap-3"
            >
              <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
                <h4 id={`grupo-${grupo.id}`} className="text-headline-sm text-text-main">
                  {nombreGrupo(grupo.nombre)}
                </h4>
                <span className="font-mono text-mono-data text-text-muted">
                  {conCantidad(delGrupo.length, 'equipo', 'equipos')}
                </span>
              </div>
              <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
                {delGrupo.map((equipo) => (
                  <li
                    key={equipo.id}
                    className="flex min-w-0 flex-col rounded-lg border border-border bg-surface px-4 py-3"
                  >
                    <span className="text-headline-sm break-words text-text-main">
                      {equipo.nombre}
                    </span>
                    <span className="text-body-md break-words text-text-muted">
                      <span className="sr-only">Club: </span>
                      {equipo.club.nombre}
                    </span>
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </section>
      ))}
    </div>
  )
}

/**
 * Directorio de equipos del portal (ruta `/equipos`, B-10) [PROPUESTA] (DEC-283): los equipos de la
 * temporada publicada agrupados por categoría y grupo, con el nombre del equipo y de su club; sin
 * estado, folio, directiva ni jugadores. Filtros de categoría y grupo en la URL (`categoria`, `grupo`).
 *
 * Refs: B-26.2, B-10, UI-020, RF-088, RF-056, RNF-012, DEC-252, DEC-257, DEC-279, DEC-283
 */
export function PortalEquipos() {
  const id = useId()
  const temporada = useTemporadaPublica()
  const { filtros, actualizar } = useFiltrosPortal()
  const sinTemporada = temporada.isError && esNoEncontrado(temporada.error)

  const { categoriaId, grupoId } = ajustarATemporada(filtros, temporada.data)
  const equipos = useEquiposPublicos(
    { categoriaId, grupoId },
    { enabled: temporada.isSuccess },
  )

  const categorias = temporada.data?.categorias ?? []
  const categoria = categorias.find(({ id: idCategoria }) => idCategoria === categoriaId)
  const grupo = categoria?.grupos.find(({ id: idGrupo }) => idGrupo === grupoId)

  const cambiarCategoria = (valor: string | undefined) =>
    actualizar({ categoria: valor, grupo: undefined })
  const cambiarGrupo = (valor: string | undefined) => actualizar({ grupo: valor })
  const limpiar = () => actualizar({ categoria: undefined, grupo: undefined, equipo: undefined })
  const valor = (texto: string) => (texto === '' ? undefined : texto)

  const chips: ChipFiltro[] = [
    categoria && {
      clave: 'categoria',
      texto: categoria.nombre,
      onQuitar: () => cambiarCategoria(undefined),
    },
    grupo && {
      clave: 'grupo',
      texto: nombreGrupo(grupo.nombre),
      onQuitar: () => cambiarGrupo(undefined),
    },
  ].filter((chip): chip is ChipFiltro => Boolean(chip))

  let contenido
  if (temporada.isPending) {
    contenido = <EstadoCarga etiqueta="Cargando los equipos…" />
  } else if (sinTemporada) {
    contenido = (
      <SinTemporada descripcion="El directorio de equipos aparece cuando la Liga publica la temporada." />
    )
  } else if (temporada.isError) {
    contenido = (
      <ErrorConsulta error={temporada.error} onReintentar={() => void temporada.refetch()} />
    )
  } else if (equipos.isPending) {
    contenido = <EstadoCarga etiqueta="Cargando los equipos…" />
  } else if (equipos.isError) {
    contenido = <ErrorConsulta error={equipos.error} onReintentar={() => void equipos.refetch()} />
  } else if (equipos.data.length === 0) {
    contenido = (
      <EstadoVacio
        titulo={
          categoria
            ? 'No hay equipos registrados en esta categoría'
            : 'Aún no hay equipos registrados en la temporada'
        }
        descripcion="Los equipos aparecen cuando la Liga los inscribe en un grupo de la temporada."
        icono={Users}
      />
    )
  } else {
    contenido = <Directorio equipos={equipos.data} />
  }

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <EncabezadoPortal
        seccion="Equipos"
        titulo="Directorio de equipos"
        temporada={temporada.data ? nombreTemporada(temporada.data.nombre) : undefined}
        descripcion="Equipos inscritos en la temporada, por categoría y grupo, con el club al que pertenecen."
      />

      {temporada.isSuccess && (
        <PanelFiltros chips={chips} onLimpiar={limpiar} columnasLg="lg:grid-cols-[1fr_1fr_auto]">
          <CampoSeleccion
            id={`${id}-categoria`}
            etiqueta="Categoría"
            value={categoriaId ?? ''}
            onChange={(evento) => cambiarCategoria(valor(evento.target.value))}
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
            value={grupoId ?? ''}
            disabled={!categoria}
            ayuda={categoria ? undefined : 'Elige una categoría para ver sus grupos.'}
            onChange={(evento) => cambiarGrupo(valor(evento.target.value))}
          >
            <option value="">Todos los grupos</option>
            {categoria?.grupos.map((opcion) => (
              <option key={opcion.id} value={opcion.id}>
                {nombreGrupo(opcion.nombre)}
              </option>
            ))}
          </CampoSeleccion>
        </PanelFiltros>
      )}

      <section aria-labelledby="titulo-equipos" className="mt-8">
        <h2 id="titulo-equipos" className="mb-4 text-headline-lg text-text-main">
          Equipos registrados
        </h2>
        {contenido}
      </section>

      <AvisoPublicacion>
        <span className="font-medium">El directorio es de consulta.</span>{' '}
        No publica directivos, jugadores ni datos de contacto de los clubes.
      </AvisoPublicacion>
    </div>
  )
}

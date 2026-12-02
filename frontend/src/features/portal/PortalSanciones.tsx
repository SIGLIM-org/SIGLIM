import { useId } from 'react'
import { Gavel, RotateCcw } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { AvisoPublicacion } from '@/features/portal/AvisoPublicacion'
import { EncabezadoPortal } from '@/features/portal/EncabezadoPortal'
import { ListaSanciones } from '@/features/portal/ListaSanciones'
import { PanelFiltros, type ChipFiltro } from '@/features/portal/PanelFiltros'
import { useSancionesPublicas, useTemporadaPublica } from '@/features/portal/api'
import { ajustarATemporada, useFiltrosPortal } from '@/features/portal/filtros'
import { nombreTemporada } from '@/features/portal/formato'
import { useOpcionesEquipo } from '@/features/portal/useOpcionesEquipo'
import { esNoEncontrado } from '@/lib/api/errores'

/**
 * Sanciones del portal (ruta `/sanciones`, B-10) [PROPUESTA] (DEC-283): las sanciones vigentes que
 * la Comisión autorizó publicar (DEC-278), filtrables por categoría (de la temporada publicada) y
 * equipo (de `GET /publico/equipos` de esa categoría), en la URL como `categoria` y `equipo`; cambiar
 * la categoría limpia el equipo. Sin temporada publicada la lista se muestra sin filtros, porque las
 * sanciones no dependen de ella. Sin datos personales salvo el nombre que el jugador autorizó (RF-145).
 *
 * Refs: B-26.2, B-10, UI-020, RF-087, RF-145, RNF-012, VAL-014, DEC-252, DEC-278, DEC-283
 */
export function PortalSanciones() {
  const id = useId()
  const temporada = useTemporadaPublica()
  const { filtros, actualizar } = useFiltrosPortal()
  const sinTemporada = temporada.isError && esNoEncontrado(temporada.error)

  /* Sin temporada (o mientras falla) no hay categorías que elegir: la lista va sin filtros. */
  const conFiltros = temporada.isSuccess
  const { categoriaId } = ajustarATemporada(filtros, temporada.data)
  const equipoId = conFiltros ? filtros.equipoId : undefined
  const { equipos } = useOpcionesEquipo(categoriaId, undefined, { enabled: conFiltros })
  const sanciones = useSancionesPublicas(
    { categoriaId, equipoId },
    { enabled: !temporada.isPending },
  )

  const categorias = temporada.data?.categorias ?? []
  const categoria = categorias.find(({ id: idCategoria }) => idCategoria === categoriaId)
  const equipo = equipos.find(({ id: idEquipo }) => idEquipo === equipoId)
  const hayFiltros = Boolean(categoriaId || equipoId)

  const cambiarCategoria = (valor: string | undefined) =>
    actualizar({ categoria: valor, equipo: undefined })
  const cambiarEquipo = (valor: string | undefined) => actualizar({ equipo: valor })
  const limpiar = () => actualizar({ categoria: undefined, grupo: undefined, equipo: undefined })

  const chips: ChipFiltro[] = [
    categoria && {
      clave: 'categoria',
      texto: categoria.nombre,
      onQuitar: () => cambiarCategoria(undefined),
    },
    equipoId && {
      clave: 'equipo',
      texto: equipo?.nombre ?? 'Equipo elegido',
      onQuitar: () => cambiarEquipo(undefined),
    },
  ].filter((chip): chip is ChipFiltro => Boolean(chip))

  let contenido
  if (temporada.isPending || sanciones.isPending) {
    contenido = <EstadoCarga etiqueta="Cargando las sanciones…" columnas={5} />
  } else if (sanciones.isError) {
    contenido = (
      <ErrorConsulta error={sanciones.error} onReintentar={() => void sanciones.refetch()} />
    )
  } else if (sanciones.data.length === 0) {
    contenido = (
      <EstadoVacio
        titulo={
          hayFiltros ? 'No hay sanciones publicadas con estos filtros' : 'No hay sanciones publicadas'
        }
        descripcion="Aquí aparecen las sanciones vigentes que la Comisión Disciplinaria autoriza publicar."
        icono={Gavel}
        accion={
          hayFiltros && (
            <Button variante="secundario" icono={RotateCcw} onClick={limpiar}>
              Limpiar filtros
            </Button>
          )
        }
      />
    )
  } else {
    contenido = <ListaSanciones sanciones={sanciones.data} />
  }

  const valor = (texto: string) => (texto === '' ? undefined : texto)

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <EncabezadoPortal
        seccion="Sanciones"
        titulo="Sanciones vigentes"
        temporada={temporada.data ? nombreTemporada(temporada.data.nombre) : undefined}
        descripcion="Suspensiones y demás sanciones en vigor que la Liga hace públicas, con su artículo del reglamento."
      />

      {conFiltros && (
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
            id={`${id}-equipo`}
            etiqueta="Equipo"
            value={equipoId ?? ''}
            onChange={(evento) => cambiarEquipo(valor(evento.target.value))}
          >
            <option value="">Todos los equipos</option>
            {equipoId && !equipo && <option value={equipoId}>Equipo elegido</option>}
            {equipos.map((opcion) => (
              <option key={opcion.id} value={opcion.id}>
                {opcion.nombre}
              </option>
            ))}
          </CampoSeleccion>
        </PanelFiltros>
      )}

      <section aria-labelledby="titulo-sanciones" className="mt-8">
        <h2 id="titulo-sanciones" className="mb-4 text-headline-lg text-text-main">
          Sanciones publicadas
        </h2>
        {sinTemporada && (
          <p className="mb-4 text-body-md text-text-muted">
            Aún no hay una temporada publicada, así que la lista se muestra sin filtros.
          </p>
        )}
        {contenido}
      </section>

      <AvisoPublicacion>
        <span className="font-medium">Solo se publican sanciones vigentes autorizadas por la Comisión Disciplinaria.</span>{' '}
        Los nombres de jugadores aparecen solo si su titular autorizó la difusión;
        nunca se publican CURP, folios ni montos.
      </AvisoPublicacion>
    </div>
  )
}

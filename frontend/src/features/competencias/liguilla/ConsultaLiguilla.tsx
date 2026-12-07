import { ListOrdered, Trophy } from 'lucide-react'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { useLiguilla } from '@/features/competencias/liguilla/api'
import { VistaLiguilla } from '@/features/competencias/liguilla/VistaLiguilla'
import { SelectorGrupoTemporada } from '@/features/temporadas/SelectorGrupoTemporada'
import { useGrupoEnUrl } from '@/features/temporadas/useGrupoEnUrl'
import { reintentarConsulta } from '@/lib/api/errores'

function Encabezado() {
  return (
    <header>
      <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">Liguilla</h1>
      <p className="mt-1 max-w-3xl text-body-md text-text-muted">
        Fase final de cada grupo: clasifican los primeros de la tabla y se eliminan en partido único, con penales si
        empatan. Elige el grupo para ver sus cruces, programar sus partidos y conocer al campeón.
      </p>
    </header>
  )
}

/**
 * Liguilla interna (B-05, UI-019, B-25.3). Temporada y grupo se eligen arriba y quedan en la URL como en F-29
 * (DEC-303); la liguilla es la de `GET /grupos/{id}/liguilla`, sin caché larga.
 */
export function ConsultaLiguilla() {
  const seleccion = useGrupoEnUrl()
  const { temporadas, listaTemporadas, categorias, grupos, grupoId } = seleccion
  const liguilla = useLiguilla(grupoId)

  if (temporadas.isPending) {
    return (
      <div className="flex flex-col gap-6">
        <Encabezado />
        <EstadoCarga etiqueta="Cargando temporadas…" filas={6} columnas={4} />
      </div>
    )
  }

  if (temporadas.isError) {
    return (
      <div className="flex flex-col gap-6">
        <Encabezado />
        <ErrorConsulta
          error={temporadas.error}
          onReintentar={reintentarConsulta(0, temporadas.error) ? () => void temporadas.refetch() : undefined}
        />
      </div>
    )
  }

  if (listaTemporadas.length === 0) {
    return (
      <div className="flex flex-col gap-6">
        <Encabezado />
        <EstadoVacio
          icono={Trophy}
          titulo="Aún no hay temporadas"
          descripcion="La liguilla se arma con la tabla de un grupo cuando termina su fase regular."
        />
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-6">
      <Encabezado />
      <SelectorGrupoTemporada seleccion={seleccion} />

      {!categorias.isPending && !categorias.isError && grupos.length === 0 && (
        <EstadoVacio
          icono={ListOrdered}
          titulo="Esta temporada no tiene grupos"
          descripcion="Los grupos se crean en la estructura de la temporada; después aparece aquí su liguilla."
        />
      )}

      {grupoId && liguilla.isPending && <EstadoCarga etiqueta="Cargando la liguilla…" filas={6} columnas={3} />}

      {grupoId && liguilla.isError && (
        <ErrorConsulta
          error={liguilla.error}
          onReintentar={reintentarConsulta(0, liguilla.error) ? () => void liguilla.refetch() : undefined}
        />
      )}

      {grupoId && liguilla.data && !liguilla.isError && (
        <VistaLiguilla key={grupoId} liguilla={liguilla.data} onRecargar={() => void liguilla.refetch()} />
      )}
    </div>
  )
}

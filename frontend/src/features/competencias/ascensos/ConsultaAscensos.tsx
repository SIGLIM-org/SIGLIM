import { useId, useMemo } from 'react'
import { useSearchParams } from 'react-router'
import { ArrowUpDown, CircleAlert, Trophy } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { useGenerarPropuesta, usePropuestasMovimiento } from '@/features/competencias/ascensos/api'
import { CategoriasOmitidas } from '@/features/competencias/ascensos/CategoriasOmitidas'
import { GENERAR_PROPUESTA } from '@/features/competencias/ascensos/etiquetas'
import { HistorialPropuestas } from '@/features/competencias/ascensos/HistorialPropuestas'
import type { CategoriaOmitida } from '@/features/competencias/ascensos/tipos'
import { VistaPropuesta } from '@/features/competencias/ascensos/VistaPropuesta'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { useTemporadas } from '@/features/temporadas/api'
import type { Temporada } from '@/features/temporadas/tipos'
import { ApiError } from '@/lib/api/ApiError'
import { reintentarConsulta } from '@/lib/api/errores'

function Encabezado() {
  return (
    <header>
      <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">Ascensos y descensos</h1>
      <p className="mt-1 max-w-3xl text-body-md text-text-muted">
        Propuesta de qué equipos suben y bajan de categoría, calculada con la tabla final de cada categoría y las
        reglas de la temporada. La valida u observa un usuario distinto de quien la generó.
      </p>
    </header>
  )
}

/** La temporada activa o, si no hay, la más reciente de la lista. */
function temporadaInicial(temporadas: readonly Temporada[]): string {
  return (temporadas.find(({ estado }) => estado === 'ACTIVA') ?? temporadas[0])?.id ?? ''
}

/** Categorías omitidas que trae un `409 RF-070` cuando ninguna se pudo calcular (DEC-316). */
function omitidasDelError(error: unknown): CategoriaOmitida[] {
  if (!(error instanceof ApiError)) {
    return []
  }
  const omitidas = error.problema.extensiones?.categoriasOmitidas

  return Array.isArray(omitidas) ? (omitidas as CategoriaOmitida[]) : []
}

/**
 * Ascensos y descensos (B-04, UI-018, B-24.2). La temporada se elige arriba y queda en la URL; se muestra la
 * propuesta más reciente y, debajo, las anteriores. Generar está para quien tiene el permiso cuando la temporada no
 * tiene propuesta o la última fue observada (RF-073, DEC-313).
 */
export function ConsultaAscensos() {
  const idSelector = useId()
  const [url, setUrl] = useSearchParams()
  const temporadas = useTemporadas(0, 100)
  const listaTemporadas = useMemo(() => temporadas.data?.contenido ?? [], [temporadas.data])
  const temporadaId = url.get('temporada') || temporadaInicial(listaTemporadas)
  const temporada = listaTemporadas.find(({ id }) => id === temporadaId)
  const propuestas = usePropuestasMovimiento(temporadaId)
  const generar = useGenerarPropuesta(temporadaId)

  if (temporadas.isPending) {
    return (
      <div className="flex flex-col gap-6">
        <Encabezado />
        <EstadoCarga etiqueta="Cargando temporadas…" filas={6} columnas={3} />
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
          descripcion="Los ascensos y descensos se proponen con la tabla final de una temporada."
        />
      </div>
    )
  }

  const lista = propuestas.data ?? []
  const [ultima, ...anteriores] = lista
  const puedeGenerarse = temporada?.estado !== 'CONFIGURACION' && (!ultima || ultima.estado === 'OBSERVADA')
  const omitidasError = omitidasDelError(generar.error)
  // Con la lista de omitidas se explica cada causa abajo; el `detail` del backend nombra el campo técnico.
  const errorGenerar =
    omitidasError.length > 0
      ? 'No se generó la propuesta: ninguna categoría se pudo calcular.'
      : generar.error instanceof ApiError
        ? generar.error.problema.detail
        : generar.error
          ? 'No se pudo generar la propuesta. Revisa tu conexión e inténtalo de nuevo.'
          : null

  const botonGenerar = (
    <ConPermiso permiso={GENERAR_PROPUESTA}>
      <Button
        icono={ArrowUpDown}
        cargando={generar.isPending}
        onClick={() => generar.mutate()}
        className="sm:self-end"
      >
        {ultima ? 'Generar nueva propuesta' : 'Generar propuesta'}
      </Button>
    </ConPermiso>
  )

  return (
    <div className="flex flex-col gap-6">
      <Encabezado />

      <div className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-4 sm:flex-row sm:items-end sm:justify-between">
        <div className="sm:w-72">
          <CampoSeleccion
            id={idSelector}
            etiqueta="Temporada"
            value={temporadaId}
            onChange={(evento) => {
              generar.reset()
              setUrl(new URLSearchParams({ temporada: evento.target.value }))
            }}
          >
            {listaTemporadas.map((opcion) => (
              <option key={opcion.id} value={opcion.id}>
                {opcion.nombre}
              </option>
            ))}
          </CampoSeleccion>
        </div>
        {propuestas.isSuccess && puedeGenerarse && ultima && botonGenerar}
      </div>

      {errorGenerar && (
        <div className="flex flex-col gap-3">
          <p
            role="alert"
            className="flex items-start gap-2 rounded-lg border border-error/30 bg-error/8 p-3 text-body-md text-error-strong"
          >
            <CircleAlert aria-hidden="true" className="mt-0.5 size-5 shrink-0" />
            <span>{errorGenerar}</span>
          </p>
          <CategoriasOmitidas
            omitidas={omitidasError}
            accion="Resuelve la causa de alguna de ellas y vuelve a generar la propuesta."
          />
        </div>
      )}

      {propuestas.isPending && <EstadoCarga etiqueta="Cargando la propuesta…" filas={6} columnas={2} />}

      {propuestas.isError && (
        <ErrorConsulta
          error={propuestas.error}
          onReintentar={reintentarConsulta(0, propuestas.error) ? () => void propuestas.refetch() : undefined}
        />
      )}

      {propuestas.isSuccess && !ultima && (
        <EstadoVacio
          icono={ArrowUpDown}
          titulo="Esta temporada aún no tiene propuesta"
          descripcion={
            temporada?.estado === 'CONFIGURACION'
              ? 'La temporada está en configuración: la propuesta se genera al terminar la fase regular.'
              : 'Se genera con la tabla final de cada categoría. Las categorías que aún no terminan su fase regular quedan fuera, con su causa.'
          }
          accion={puedeGenerarse ? botonGenerar : undefined}
        />
      )}

      {ultima && <VistaPropuesta key={ultima.id} propuesta={ultima} />}

      {anteriores.length > 0 && <HistorialPropuestas propuestas={anteriores} />}
    </div>
  )
}

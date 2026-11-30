import { useEffect, useState, type KeyboardEvent } from 'react'
import { useSearchParams } from 'react-router'
import { FolderSearch } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { useExpedientes } from '@/features/disciplina/expedientes/api'
import { estadoExpediente } from '@/features/disciplina/expedientes/etiquetas'
import { FilaExpediente } from '@/features/disciplina/expedientes/FilaExpediente'
import type { EstadoExpediente } from '@/features/disciplina/expedientes/tipos'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

/** Expedientes por página de la pestaña activa. */
const TAMANO_PAGINA = 20
const formatoEntero = new Intl.NumberFormat('es-MX')
const CLASE_ENCABEZADO = 'px-4 py-3 text-left text-label-sm uppercase tracking-wide text-text-muted'

/**
 * Pestañas de F-30. «En recurso» y «Cerrado» no se muestran: los recursos son backlog (RF-067) y ningún
 * expediente llega todavía a esos estados.
 */
const pestanas = [
  { estado: 'ABIERTO', texto: 'Abiertos', vacia: 'No hay expedientes abiertos' },
  { estado: 'EN_REVISION', texto: 'En revisión', vacia: 'No hay expedientes en revisión' },
  { estado: 'RESUELTO', texto: 'Resueltos', vacia: 'No hay expedientes resueltos' },
] as const satisfies readonly { estado: EstadoExpediente; texto: string; vacia: string }[]

type EstadoPestana = (typeof pestanas)[number]['estado']

function esEstadoPestana(valor: string | null): valor is EstadoPestana {
  return pestanas.some((pestana) => pestana.estado === valor)
}

/**
 * Página de la ruta `/app/disciplina/expedientes` (F-30, H-27.3). Exige consultar expedientes; el backend
 * decide el alcance (la Comisión ve los de la liga, VAL-024).
 */
export function PantallaExpedientes() {
  return (
    <ConPermiso permiso="disciplina.expediente:CONSULTAR" alternativa={<PaginaSinPermiso rutaInicio="/app" />}>
      <BandejaExpedientes />
    </ConPermiso>
  )
}

/**
 * Bandeja de expedientes disciplinarios (F-30, UI-015, RF-057, RF-058): pestañas por estado sincronizadas
 * con `?estado=` y su total, en el orden del backend (el más antiguo primero). Cada fila lleva al
 * expediente, donde se inicia la revisión o se resuelve.
 */
function BandejaExpedientes() {
  const [parametros, setParametros] = useSearchParams()
  const valor = parametros.get('estado')
  const estado: EstadoPestana = esEstadoPestana(valor) ? valor : 'ABIERTO'
  const [pagina, setPagina] = useState(0)
  const [ahora] = useState(() => Date.now())
  const activa = useExpedientes({ estado, pagina, tamano: TAMANO_PAGINA })
  const abiertos = useExpedientes({ estado: 'ABIERTO', tamano: 1 })
  const enRevision = useExpedientes({ estado: 'EN_REVISION', tamano: 1 })
  const resueltos = useExpedientes({ estado: 'RESUELTO', tamano: 1 })
  const datos = activa.data
  const filas = datos?.contenido ?? []
  const pestanaActiva = pestanas.find((pestana) => pestana.estado === estado) ?? pestanas[0]
  const totales: Record<EstadoPestana, number | undefined> = {
    ABIERTO: abiertos.data?.totalElementos,
    EN_REVISION: enRevision.data?.totalElementos,
    RESUELTO: resueltos.data?.totalElementos,
  }

  // Si la página quedó vacía (otro integrante resolvió el último), se vuelve a la última con filas.
  useEffect(() => {
    if (datos && datos.contenido.length === 0 && pagina > 0) {
      setPagina(Math.max(0, datos.totalPaginas - 1))
    }
  }, [datos, pagina])

  const cambiarPestana = (siguiente: EstadoPestana) => {
    setParametros(
      (actuales) => {
        const nuevos = new URLSearchParams(actuales)
        nuevos.set('estado', siguiente)
        return nuevos
      },
      { replace: true },
    )
    setPagina(0)
  }

  const navegarPestanas = (evento: KeyboardEvent<HTMLDivElement>) => {
    if (evento.key !== 'ArrowLeft' && evento.key !== 'ArrowRight') {
      return
    }
    evento.preventDefault()
    const indice = pestanas.findIndex((pestana) => pestana.estado === estado)
    const paso = evento.key === 'ArrowRight' ? 1 : -1
    const siguiente = pestanas[(indice + paso + pestanas.length) % pestanas.length].estado
    cambiarPestana(siguiente)
    document.getElementById(`pestana-expedientes-${siguiente}`)?.focus()
  }

  return (
    <div className="flex min-w-0 flex-col gap-6">
      <header className="flex flex-col gap-2">
        <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">Expedientes disciplinarios</h1>
        <p className="max-w-3xl text-body-md text-text-muted">
          Se abren solos cuando se aprueba una cédula con una incidencia que lo requiere. Inicia la revisión y
          resuélvelos con un artículo del reglamento.
        </p>
      </header>

      <section aria-label="Bandeja de expedientes" className="flex flex-col gap-4">
        <div
          role="tablist"
          aria-label="Filtrar por estado"
          onKeyDown={navegarPestanas}
          className="flex w-fit max-w-full flex-wrap gap-1 rounded-md bg-border/50 p-1"
        >
          {pestanas.map((pestana) => {
            const seleccionada = pestana.estado === estado
            const cuenta = totales[pestana.estado]
            const { icono: Icono } = estadoExpediente[pestana.estado]

            return (
              <button
                key={pestana.estado}
                type="button"
                role="tab"
                id={`pestana-expedientes-${pestana.estado}`}
                aria-selected={seleccionada}
                aria-controls="panel-expedientes"
                tabIndex={seleccionada ? 0 : -1}
                onClick={() => cambiarPestana(pestana.estado)}
                className={[
                  'inline-flex min-h-11 shrink-0 items-center gap-2 rounded-md px-4 text-label-md transition-colors',
                  seleccionada ? 'bg-surface text-text-main shadow-sm' : 'text-text-muted hover:text-text-main',
                ].join(' ')}
              >
                <Icono aria-hidden="true" className="size-4 shrink-0" />
                {pestana.texto}
                {cuenta !== undefined && (
                  <span className="rounded-[6px] bg-border px-1.5 font-mono text-body-sm tabular-nums text-text-main">
                    {formatoEntero.format(cuenta)}
                  </span>
                )}
              </button>
            )
          })}
        </div>

        <div
          role="tabpanel"
          id="panel-expedientes"
          aria-labelledby={`pestana-expedientes-${estado}`}
          className="flex flex-col gap-3"
        >
          {activa.isPending ? (
            <EstadoCarga etiqueta="Cargando expedientes…" filas={4} columnas={5} />
          ) : activa.isError ? (
            <ErrorConsulta error={activa.error} onReintentar={() => void activa.refetch()} />
          ) : filas.length === 0 ? (
            <EstadoVacio icono={FolderSearch} titulo={pestanaActiva.vacia} />
          ) : (
            <>
              <div className="overflow-hidden rounded-lg border border-border bg-surface">
                <table className="block w-full lg:table">
                  <caption className="sr-only">Expedientes {pestanaActiva.texto.toLowerCase()}</caption>
                  <thead className="hidden border-b border-border bg-background lg:table-header-group">
                    <tr>
                      <th scope="col" className={CLASE_ENCABEZADO}>
                        Folio
                      </th>
                      <th scope="col" className={CLASE_ENCABEZADO}>
                        Partido e incidencia
                      </th>
                      <th scope="col" className={CLASE_ENCABEZADO}>
                        Involucrados
                      </th>
                      <th scope="col" className={CLASE_ENCABEZADO}>
                        Antigüedad
                      </th>
                      <th scope="col" className={CLASE_ENCABEZADO}>
                        Estado
                      </th>
                      <th scope="col" className={`${CLASE_ENCABEZADO} text-right`}>
                        Acción
                      </th>
                    </tr>
                  </thead>
                  <tbody className="block lg:table-row-group">
                    {filas.map((fila) => (
                      <FilaExpediente key={fila.id} fila={fila} ahora={ahora} />
                    ))}
                  </tbody>
                </table>
              </div>
              {(datos?.totalPaginas ?? 0) > 1 && (
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="order-first w-full text-center text-body-sm text-text-muted sm:order-none sm:w-auto">
                    Página {pagina + 1} de {datos?.totalPaginas}
                  </span>
                  <Button variante="secundario" disabled={pagina === 0} onClick={() => setPagina((actual) => actual - 1)}>
                    Anterior
                  </Button>
                  <Button
                    variante="secundario"
                    disabled={pagina + 1 >= (datos?.totalPaginas ?? 1)}
                    onClick={() => setPagina((actual) => actual + 1)}
                  >
                    Siguiente
                  </Button>
                </div>
              )}
            </>
          )}
        </div>
      </section>
    </div>
  )
}

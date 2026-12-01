import { useId, useRef, useState } from 'react'
import { History, Info, X } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { useDialogoModal } from '@/components/ui/useDialogoModal'
import { TAMANO_HISTORIAL, useHistorialPartido } from '@/features/arbitraje/designaciones/api'
import { ElementoHistorialDesignacion } from '@/features/arbitraje/designaciones/ElementoHistorialDesignacion'
import { nombrePartido, textoTotalDesignaciones } from '@/features/arbitraje/designaciones/etiquetas'
import { formatearFechaHoraConAnio } from '@/features/arbitraje/designaciones/fechas'
import { FiltroVigencia } from '@/features/arbitraje/designaciones/FiltroVigencia'
import type { PartidoDesignable } from '@/features/arbitraje/designaciones/tipos'
import { PaginacionArbitros } from '@/features/arbitraje/PaginacionArbitros'
import { esNoEncontrado, reintentarConsulta } from '@/lib/api/errores'

type Props = {
  partido: Pick<PartidoDesignable, 'id' | 'inicio' | 'equipoLocal' | 'equipoVisitante'>
  onCerrar: () => void
}

/**
 * Historial de designaciones de un partido en un diálogo (B-10.2, F-24, DEC-263, DEC-264): cada
 * árbitro que se designó, vigente o sin vigencia con su motivo, de la designación más reciente a la
 * más antigua, con el filtro de vigencia y 20 por página. Solo lectura. Escape o «Cerrar» lo
 * cierran y el foco vuelve al botón «Historial» de la tarjeta.
 *
 * Refs: B-10.2, F-24, RF-024, UI-025, DEC-78, DEC-260 a DEC-264
 */
export function ModalHistorialPartido({ partido, onCerrar }: Props) {
  const dialogoRef = useDialogoModal()
  const listaRef = useRef<HTMLOListElement>(null)
  const id = useId()
  const idTitulo = `${id}-titulo`
  const idDescripcion = `${id}-descripcion`
  const [vigente, setVigente] = useState<boolean | undefined>(undefined)
  const [pagina, setPagina] = useState(0)
  const consulta = useHistorialPartido(partido.id, { vigente, pagina, tamano: TAMANO_HISTORIAL })
  const noEncontrado = esNoEncontrado(consulta.error)
  const datos = consulta.isError ? undefined : consulta.data

  const irAPagina = (nueva: number) => {
    setPagina(nueva)
    listaRef.current?.focus()
  }

  return (
    <dialog
      ref={dialogoRef}
      aria-labelledby={idTitulo}
      aria-describedby={idDescripcion}
      onCancel={(evento) => {
        evento.preventDefault()
        onCerrar()
      }}
      className="m-auto max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-xl overflow-hidden rounded-lg border border-border bg-surface p-0 text-text-main shadow-overlay backdrop:bg-surface-dark/50"
    >
      <div className="flex max-h-[calc(100dvh-2rem)] flex-col">
        <div className="flex items-start justify-between gap-3 border-b border-border p-4 sm:px-6">
          <div className="min-w-0">
            <h2 id={idTitulo} className="text-headline-md text-balance">
              Historial de designaciones
            </h2>
            <p id={idDescripcion} className="mt-1 break-words text-body-sm text-text-muted">
              {nombrePartido(partido)} ·{' '}
              <span className="tabular-nums">{formatearFechaHoraConAnio(partido.inicio)}</span>
            </p>
          </div>
          <button
            type="button"
            aria-label="Cerrar historial"
            onClick={onCerrar}
            className="inline-flex size-11 shrink-0 items-center justify-center rounded-md text-text-muted transition-colors hover:bg-background hover:text-text-main"
          >
            <X aria-hidden="true" className="size-5" />
          </button>
        </div>

        <div className="flex min-h-0 flex-1 flex-col gap-4 overflow-y-auto p-4 sm:px-6">
          {!noEncontrado && (
            <div className="flex flex-wrap items-center justify-between gap-3">
              <FiltroVigencia
                vigente={vigente}
                onCambiar={(valor) => {
                  setVigente(valor)
                  setPagina(0)
                }}
              />
              <p aria-live="polite" className="text-body-sm tabular-nums text-text-muted">
                {datos ? textoTotalDesignaciones(datos.totalElementos) : null}
              </p>
            </div>
          )}

          {consulta.isPending && (
            <EstadoCarga etiqueta="Cargando el historial…" filas={3} columnas={2} />
          )}

          {noEncontrado && (
            <p
              role="status"
              className="flex items-start gap-2 rounded-md border border-border bg-background p-3 text-body-md text-text-main"
            >
              <Info aria-hidden="true" className="mt-0.5 size-5 shrink-0 text-text-muted" />
              El partido ya no está disponible.
            </p>
          )}

          {consulta.isError && !noEncontrado && (
            <ErrorConsulta
              error={consulta.error}
              onReintentar={
                reintentarConsulta(0, consulta.error) ? () => void consulta.refetch() : undefined
              }
            />
          )}

          {datos && datos.contenido.length === 0 && (
            <EstadoVacio
              icono={History}
              titulo={
                vigente === undefined
                  ? 'Este partido aún no tiene designaciones'
                  : 'Este partido no tiene designaciones con este filtro'
              }
              accion={
                vigente === undefined ? undefined : (
                  <Button
                    variante="secundario"
                    onClick={() => {
                      setVigente(undefined)
                      setPagina(0)
                    }}
                  >
                    Ver todas
                  </Button>
                )
              }
            />
          )}

          {datos && datos.contenido.length > 0 && (
            <>
              <ol
                ref={listaRef}
                tabIndex={-1}
                aria-label={`Designaciones de ${nombrePartido(partido)}`}
                aria-busy={consulta.isFetching || undefined}
                className="flex flex-col"
              >
                {datos.contenido.map((designacion) => (
                  <ElementoHistorialDesignacion
                    key={designacion.id}
                    designacion={designacion}
                    variante="partido"
                  />
                ))}
              </ol>

              {datos.totalPaginas > 1 && (
                <PaginacionArbitros
                  etiqueta="Páginas del historial"
                  pagina={pagina}
                  totalPaginas={datos.totalPaginas}
                  onCambiarPagina={irAPagina}
                />
              )}
            </>
          )}
        </div>

        <div className="flex justify-end border-t border-border p-4 sm:px-6">
          <Button variante="secundario" onClick={onCerrar}>
            Cerrar
          </Button>
        </div>
      </div>
    </dialog>
  )
}

import { useEffect, useId, useMemo, useRef, useState } from 'react'
import { History, Info, UserSearch } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { useArbitros } from '@/features/arbitraje/api'
import { TAMANO_HISTORIAL, useHistorialArbitro } from '@/features/arbitraje/designaciones/api'
import { ElementoHistorialDesignacion } from '@/features/arbitraje/designaciones/ElementoHistorialDesignacion'
import { nombreArbitro, textoTotalDesignaciones } from '@/features/arbitraje/designaciones/etiquetas'
import { FiltroVigencia } from '@/features/arbitraje/designaciones/FiltroVigencia'
import { PaginacionArbitros } from '@/features/arbitraje/PaginacionArbitros'
import type { Arbitro } from '@/features/arbitraje/tipos'
import { esNoEncontrado, reintentarConsulta } from '@/lib/api/errores'

/**
 * [PROPUESTA] Árbitros validados del selector (DEC-265): una liga municipal no llega a 100, el
 * máximo de una página del API. Si llegara, haría falta búsqueda en el backend.
 */
const MAXIMO_ARBITROS = 100

type Props = {
  /** `?arbitroId=` de la URL; `null` si no se ha elegido. */
  arbitroId: string | null
  /** Pone el árbitro en la URL, o lo quita con `null`. */
  onElegir: (arbitroId: string | null) => void
}

type Filtro = {
  /** Árbitro al que pertenecen el filtro y la página; al cambiar de árbitro vuelven a empezar. */
  para: string | null
  vigente?: boolean
  pagina: number
}

const comparador = new Intl.Collator('es-MX', { sensitivity: 'base' })

/** Por nombre y luego por club; los nombres reservados van al final (DEC-78, DEC-265). */
function ordenarArbitros(arbitros: readonly Arbitro[]): Arbitro[] {
  return [...arbitros].sort((primero, segundo) => {
    const a = primero.persona.nombreCompleto || null
    const b = segundo.persona.nombreCompleto || null

    if (a === null || b === null) {
      if (a !== b) {
        return a === null ? 1 : -1
      }
    } else {
      const porNombre = comparador.compare(a, b)
      if (porNombre !== 0) {
        return porNombre
      }
    }

    return comparador.compare(primero.club.nombre, segundo.club.nombre)
  })
}

function textoOpcion(arbitro: Arbitro): string {
  return `${arbitro.persona.nombreCompleto || 'Nombre reservado'} · ${arbitro.club.nombre}`
}

/**
 * Pestaña «Historial por árbitro» de F-24 (B-10.2, DEC-263 a DEC-265): elige un árbitro validado de
 * la liga y lista sus designaciones vigentes y sin vigencia, de la más reciente a la más antigua,
 * con el filtro de vigencia y 20 por página. El árbitro vive en la URL (`?arbitroId=`); uno que ya
 * no existe o queda fuera del ámbito (un enlace viejo) se avisa y se quita de la URL.
 *
 * Refs: B-10.2, F-24, RF-024, UI-025, DEC-260 a DEC-265
 */
export function HistorialArbitro({ arbitroId, onElegir }: Props) {
  const id = useId()
  const listaRef = useRef<HTMLOListElement>(null)
  const [filtro, setFiltro] = useState<Filtro>({ para: arbitroId, pagina: 0 })
  const [aviso, setAviso] = useState<string | null>(null)
  const vigente = filtro.para === arbitroId ? filtro.vigente : undefined
  const pagina = filtro.para === arbitroId ? filtro.pagina : 0

  const arbitros = useArbitros({ estado: 'VALIDADO', pagina: 0, tamano: MAXIMO_ARBITROS })
  const ordenados = useMemo(() => ordenarArbitros(arbitros.data?.contenido ?? []), [arbitros.data])
  const consulta = useHistorialArbitro(
    arbitroId ?? '',
    { vigente, pagina, tamano: TAMANO_HISTORIAL },
    arbitroId !== null,
  )
  const noEncontrado = esNoEncontrado(consulta.error)

  useEffect(() => {
    if (arbitroId !== null && noEncontrado) {
      setAviso('Ese árbitro no está disponible.')
      onElegir(null)
    }
  }, [arbitroId, noEncontrado, onElegir])

  const datos = arbitroId !== null && !consulta.isError ? consulta.data : undefined
  const primero = datos?.contenido[0]
  // Un árbitro del enlace que no está en la lista (p. ej. dado de baja) se nombra con su historial.
  const fueraDeLista =
    arbitroId !== null && !ordenados.some((arbitro) => arbitro.id === arbitroId)

  const cambiarFiltro = (cambios: Omit<Filtro, 'para'>) =>
    setFiltro({ para: arbitroId, ...cambios })

  const irAPagina = (nueva: number) => {
    cambiarFiltro({ vigente, pagina: nueva })
    listaRef.current?.focus()
  }

  return (
    <div className="flex min-w-0 flex-col gap-4">
      {aviso && (
        <p
          role="status"
          className="flex items-start gap-2 rounded-md border border-border bg-background p-3 text-body-md text-text-main"
        >
          <Info aria-hidden="true" className="mt-0.5 size-5 shrink-0 text-text-muted" />
          {aviso}
        </p>
      )}

      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="w-full sm:max-w-md">
          {arbitros.isError ? (
            <ErrorConsulta
              error={arbitros.error}
              onReintentar={
                reintentarConsulta(0, arbitros.error) ? () => void arbitros.refetch() : undefined
              }
            />
          ) : (
            <CampoSeleccion
              id={`${id}-arbitro`}
              etiqueta="Árbitro"
              value={arbitroId ?? ''}
              disabled={arbitros.isPending}
              onChange={(evento) => {
                setAviso(null)
                onElegir(evento.target.value || null)
              }}
            >
              <option value="">
                {arbitros.isPending ? 'Cargando árbitros…' : 'Elige un árbitro'}
              </option>
              {fueraDeLista && (
                <option value={arbitroId}>
                  {primero
                    ? `${nombreArbitro(primero)} · ${primero.arbitro.club.nombre}`
                    : 'Árbitro del enlace'}
                </option>
              )}
              {ordenados.map((arbitro) => (
                <option key={arbitro.id} value={arbitro.id}>
                  {textoOpcion(arbitro)}
                </option>
              ))}
            </CampoSeleccion>
          )}
        </div>

        {arbitroId !== null && (
          <FiltroVigencia
            vigente={vigente}
            onCambiar={(valor) => cambiarFiltro({ vigente: valor, pagina: 0 })}
          />
        )}
      </div>

      {arbitroId === null ? (
        <EstadoVacio
          icono={UserSearch}
          titulo="Elige un árbitro para ver su historial"
          descripcion="Verás sus designaciones vigentes y las que perdieron vigencia, con el motivo del cambio."
        />
      ) : (
        <section aria-label="Historial del árbitro" className="flex min-w-0 flex-col gap-3">
          <p aria-live="polite" className="text-body-sm tabular-nums text-text-muted">
            {datos
              ? `${textoTotalDesignaciones(datos.totalElementos)}${
                  datos.totalElementos > 0 ? ', de la más reciente a la más antigua' : ''
                }`
              : null}
          </p>

          {consulta.isPending && (
            <EstadoCarga etiqueta="Cargando el historial…" filas={4} columnas={2} />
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
                  ? 'Este árbitro no tiene designaciones'
                  : 'Este árbitro no tiene designaciones con este filtro'
              }
              accion={
                vigente === undefined ? undefined : (
                  <Button
                    variante="secundario"
                    onClick={() => cambiarFiltro({ vigente: undefined, pagina: 0 })}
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
                aria-label="Designaciones del árbitro"
                aria-busy={consulta.isFetching || undefined}
                className="flex flex-col rounded-lg border border-border bg-surface p-4"
              >
                {datos.contenido.map((designacion) => (
                  <ElementoHistorialDesignacion
                    key={designacion.id}
                    designacion={designacion}
                    variante="arbitro"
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
        </section>
      )}
    </div>
  )
}

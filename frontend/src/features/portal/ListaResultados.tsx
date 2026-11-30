import { CalendarDays, FileCheck2, Gavel } from 'lucide-react'
import { Insignia } from '@/components/ui/Insignia'
import { formatearDiaLargo, formatearHora } from '@/features/canchas/fechas'
import {
  agruparPorDia,
  conCantidad,
  etiquetaCategoriaGrupo,
  etiquetaJornada,
} from '@/features/portal/formato'
import type { ResultadoPublico } from '@/features/portal/tipos'

type Props = {
  /** Resultados oficiales tal como los devuelve el backend, del más reciente al más antiguo. */
  resultados: ResultadoPublico[]
}

const clasesEtiqueta =
  'inline-flex items-center rounded-md border border-border bg-background px-2 py-0.5 text-body-sm text-text-muted'

/** «Halcones 2, Toros 1»: lo que se lee en lugar del marcador visual. */
function marcadorAccesible({ equipoLocal, equipoVisitante, marcador }: ResultadoPublico): string {
  return `${equipoLocal.nombre} ${marcador.golesLocal}, ${equipoVisitante.nombre} ${marcador.golesVisitante}`
}

/**
 * Resultados oficiales agrupados por día (DEC-255): hora, «Categoría · Grupo», jornada, los equipos a
 * los lados del marcador grande, los penales si hubo tanda y los rótulos «Por default» y «Corregido
 * por resolución». El contrato no trae cancha, cédula, árbitro ni el marcador anterior (D-15). En
 * pantallas pequeñas la tarjeta se apila.
 *
 * Refs: H-19.2, F-03, UI-020, RF-083, RF-052, VAL-014, DEC-255
 */
export function ListaResultados({ resultados }: Props) {
  const dias = agruparPorDia(resultados)

  return (
    <ul aria-label="Resultados por día" className="flex flex-col gap-6">
      {dias.map(({ fecha, elementos }) => (
        <li key={fecha} className="flex flex-col gap-3">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-border pb-2">
            <h3 className="flex items-center gap-2 text-headline-sm text-text-main">
              <CalendarDays aria-hidden="true" className="size-5 shrink-0 text-primary" />
              <time dateTime={fecha}>{formatearDiaLargo(fecha)}</time>
            </h3>
            <span className="font-mono text-mono-data text-text-muted">
              {conCantidad(elementos.length, 'resultado', 'resultados')}
            </span>
          </div>

          <ul className="flex flex-col gap-3">
            {elementos.map((resultado) => {
              const { marcador } = resultado
              const hayPenales =
                marcador.penalesLocal !== undefined && marcador.penalesVisitante !== undefined

              return (
                <li
                  key={resultado.partidoId}
                  className="flex flex-col gap-4 rounded-lg border border-border bg-surface p-4"
                >
                  <div className="flex flex-wrap items-center gap-2">
                    <time
                      dateTime={resultado.inicio}
                      className="font-mono text-mono-data text-text-main"
                    >
                      {formatearHora(resultado.inicio)}
                    </time>
                    <span className={clasesEtiqueta}>
                      {etiquetaCategoriaGrupo(resultado.categoria, resultado.grupo)}
                    </span>
                    <span className={clasesEtiqueta}>{etiquetaJornada(resultado.jornada)}</span>
                    {(marcador.porDefault || resultado.corregido) && (
                      <span className="flex flex-wrap gap-2 sm:ml-auto">
                        {marcador.porDefault && (
                          <Insignia variante="advertencia" icono={Gavel}>
                            Por default
                          </Insignia>
                        )}
                        {resultado.corregido && (
                          <Insignia variante="informacion" icono={FileCheck2}>
                            Corregido por resolución
                          </Insignia>
                        )}
                      </span>
                    )}
                  </div>

                  <div className="flex flex-col items-center gap-1.5">
                    <p className="sr-only">{marcadorAccesible(resultado)}</p>
                    <div
                      aria-hidden="true"
                      className="flex w-full flex-col items-center gap-2 text-center sm:grid sm:grid-cols-[1fr_auto_1fr] sm:gap-6"
                    >
                      <span className="min-w-0 text-headline-sm text-balance break-words text-text-main sm:text-right">
                        {resultado.equipoLocal.nombre}
                      </span>
                      <span className="rounded-md bg-surface-dark px-3 py-1 font-mono text-mono-score whitespace-nowrap tabular-nums text-on-surface-dark">
                        {marcador.golesLocal} – {marcador.golesVisitante}
                      </span>
                      <span className="min-w-0 text-headline-sm text-balance break-words text-text-main sm:text-left">
                        {resultado.equipoVisitante.nombre}
                      </span>
                    </div>
                    {hayPenales && (
                      <p className="rounded-md bg-background px-2 py-0.5 font-mono text-mono-data tabular-nums text-text-muted">
                        Penales {marcador.penalesLocal} – {marcador.penalesVisitante}
                      </p>
                    )}
                  </div>
                </li>
              )
            })}
          </ul>
        </li>
      ))}
    </ul>
  )
}

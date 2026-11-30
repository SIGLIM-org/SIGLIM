import { CalendarDays, MapPin } from 'lucide-react'
import { formatearDiaLargo, formatearHora } from '@/features/canchas/fechas'
import { InsigniaEstadoPartido } from '@/features/portal/InsigniaEstadoPartido'
import {
  agruparPorCancha,
  agruparPorDia,
  conCantidad,
  etiquetaCategoriaGrupo,
  etiquetaJornada,
} from '@/features/portal/formato'
import type { PartidoPublico } from '@/features/portal/tipos'

type Props = {
  /** Partidos tal como los devuelve el backend: solo lo publicado (VAL-014). */
  partidos: PartidoPublico[]
}

const clasesEtiqueta =
  'inline-flex items-center rounded-md border border-border bg-background px-2 py-0.5 text-body-sm text-text-muted'

function lugar(cancha: string, sede?: string): string {
  return sede ? `${cancha} · ${sede}` : cancha
}

/**
 * Programación publicada agrupada por día y, dentro, por cancha (DEC-255). Cada partido muestra la
 * hora, «Categoría · Grupo», la jornada, los equipos y su estado. En `lg` es una fila; en pantallas
 * pequeñas, una tarjeta con la hora y el estado arriba, los equipos en dos líneas y la cancha y las
 * etiquetas abajo (F-02). No muestra causa de suspensión ni nueva hora: no están en el contrato (D-15).
 *
 * Refs: H-19.2, F-01, F-02, UI-020, RF-082, VAL-014, DEC-255
 */
export function ListaProgramacion({ partidos }: Props) {
  const dias = agruparPorDia(partidos)

  return (
    <ul aria-label="Partidos por día" className="flex flex-col gap-6">
      {dias.map(({ fecha, elementos }) => (
        <li key={fecha} className="flex flex-col gap-3">
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-surface-dark px-4 py-3 text-on-surface-dark">
            <h3 className="flex items-center gap-2 text-headline-sm">
              <CalendarDays aria-hidden="true" className="size-5 shrink-0" />
              <time dateTime={fecha}>{formatearDiaLargo(fecha)}</time>
            </h3>
            <span className="rounded-md bg-on-surface-dark/10 px-2 py-0.5 font-mono text-mono-data">
              {conCantidad(elementos.length, 'partido', 'partidos')}
            </span>
          </div>

          <ul className="flex flex-col gap-3">
            {agruparPorCancha(elementos).map((grupo) => (
              <li
                key={`${grupo.cancha}|${grupo.sede ?? ''}`}
                className="overflow-hidden rounded-lg border border-border bg-surface"
              >
                <div className="hidden items-center justify-between gap-3 border-b border-border bg-background px-4 py-2.5 lg:flex">
                  <h4 className="flex items-center gap-2 text-label-md text-text-main">
                    <MapPin aria-hidden="true" className="size-4 shrink-0 text-text-muted" />
                    {grupo.cancha}
                  </h4>
                  {grupo.sede && (
                    <span className="text-body-sm text-text-muted">{grupo.sede}</span>
                  )}
                </div>

                <ul className="divide-y divide-border">
                  {grupo.partidos.map((partido) => (
                    <li
                      key={partido.id}
                      className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-3 p-4 lg:grid-cols-[5rem_1fr_auto] lg:gap-y-1.5"
                    >
                      <time
                        dateTime={partido.inicio}
                        className="col-start-1 row-start-1 self-center font-mono text-mono-data text-text-main lg:row-span-2 lg:grid lg:min-h-12 lg:place-items-center lg:rounded-md lg:bg-background"
                      >
                        {formatearHora(partido.inicio)}
                      </time>

                      <div className="col-start-2 row-start-1 justify-self-end self-center lg:col-start-3 lg:row-span-2">
                        <InsigniaEstadoPartido estado={partido.estado} />
                      </div>

                      <p className="col-span-2 row-start-2 flex flex-col text-headline-sm text-text-main lg:col-span-1 lg:col-start-2 lg:flex-row lg:flex-wrap lg:items-baseline lg:gap-x-2">
                        <span>{partido.equipoLocal.nombre}</span>
                        <span className="text-body-sm text-text-muted">vs.</span>
                        <span>{partido.equipoVisitante.nombre}</span>
                      </p>

                      <p className="col-span-2 row-start-3 flex items-center gap-1.5 text-body-sm text-text-muted lg:hidden">
                        <MapPin aria-hidden="true" className="size-4 shrink-0" />
                        {lugar(partido.cancha.nombre, partido.sede)}
                      </p>

                      <p className="col-span-2 row-start-4 flex flex-wrap gap-2 lg:col-span-1 lg:col-start-2 lg:row-start-1">
                        <span className={clasesEtiqueta}>
                          {etiquetaCategoriaGrupo(partido.categoria, partido.grupo)}
                        </span>
                        <span className={clasesEtiqueta}>{etiquetaJornada(partido.jornada)}</span>
                      </p>
                    </li>
                  ))}
                </ul>
              </li>
            ))}
          </ul>
        </li>
      ))}
    </ul>
  )
}

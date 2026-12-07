import { Bot, CircleCheck, CircleSlash, EyeOff, Flag, MapPin } from 'lucide-react'
import { Insignia } from '@/components/ui/Insignia'
import {
  etiquetaFuncion,
  nombreArbitro,
  nombrePartido,
} from '@/features/arbitraje/designaciones/etiquetas'
import { formatearFechaHoraConAnio } from '@/features/arbitraje/designaciones/fechas'
import type { HistorialDesignacion } from '@/features/arbitraje/designaciones/tipos'
import {
  etiquetaEstadoPartido,
  varianteEstadoPartido,
} from '@/features/programacion/etiquetas'

type Props = {
  designacion: HistorialDesignacion
  /**
   * `partido`: el historial de un partido muestra a cada árbitro y su club. `arbitro`: el de un
   * árbitro muestra cada partido con su estado y su jornada.
   */
  variante: 'partido' | 'arbitro'
}

/**
 * Una designación del historial (B-10.2, F-24, DEC-264) como paso de una línea de tiempo: cuándo se
 * designó, la función, «Vigente» o «Sin vigencia» con su motivo y «Automática» si la hizo la
 * asignación automática. No muestra quién designó ni cuándo terminó: el contrato no lo expone y la
 * sustitución se entiende por la fila siguiente y su motivo (DEC-262). Va dentro de un `<ol>`.
 *
 * Refs: B-10.2, F-24, RF-024, DEC-78, DEC-262, DEC-264
 */
export function ElementoHistorialDesignacion({ designacion, variante }: Props) {
  const { funcion, vigente, automatica, designadoEn, motivoCambio, arbitro, partido } = designacion

  return (
    <li className="group relative grid grid-cols-[1rem_minmax(0,1fr)] gap-x-3">
      <span aria-hidden="true" className="relative flex justify-center">
        <span
          className={[
            'mt-1.5 size-2.5 rounded-full border-2',
            vigente ? 'border-success bg-success' : 'border-text-muted bg-surface',
          ].join(' ')}
        />
        <span className="absolute top-5 bottom-0 w-px bg-border group-last:hidden" />
      </span>

      <div className="flex min-w-0 flex-col gap-1.5 pb-5 group-last:pb-0">
        <div className="flex flex-wrap items-center gap-1.5">
          <Insignia variante={funcion === 'CENTRAL' ? 'informacion' : 'neutra'} icono={Flag}>
            {etiquetaFuncion[funcion]}
          </Insignia>
          {vigente ? (
            <Insignia variante="exito" icono={CircleCheck}>
              Vigente
            </Insignia>
          ) : (
            <Insignia variante="neutra" icono={CircleSlash}>
              Sin vigencia
            </Insignia>
          )}
          {automatica && (
            <Insignia variante="informacion" icono={Bot}>
              Automática
            </Insignia>
          )}
        </div>

        {variante === 'partido' ? (
          <p className="flex min-w-0 flex-wrap items-baseline gap-x-2 gap-y-0.5">
            <span className="break-words text-label-md text-text-main">
              {nombreArbitro(designacion)}
            </span>
            <span className="break-words text-body-sm text-text-muted">{arbitro.club.nombre}</span>
          </p>
        ) : (
          <div className="flex min-w-0 flex-col gap-1">
            <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <p className="break-words text-label-md text-text-main">{nombrePartido(partido)}</p>
              <Insignia variante={varianteEstadoPartido[partido.estado]}>
                {etiquetaEstadoPartido[partido.estado]}
              </Insignia>
              {partido.jornada.estadoPublicacion !== 'PUBLICADO' && (
                <Insignia variante="advertencia" icono={EyeOff}>
                  Jornada sin publicar
                </Insignia>
              )}
            </div>
            <p className="flex flex-wrap items-center gap-x-3 gap-y-0.5 text-body-sm text-text-muted">
              <time dateTime={partido.inicio} className="tabular-nums text-text-main">
                {formatearFechaHoraConAnio(partido.inicio)}
              </time>
              <span className="inline-flex items-center gap-1">
                <MapPin aria-hidden="true" className="size-3.5 shrink-0" />
                {partido.cancha.nombre}
              </span>
            </p>
            <p className="break-words text-body-sm text-text-muted">
              {partido.categoria.nombre} · {partido.grupo.nombre} · Jornada{' '}
              <span className="font-mono tabular-nums">{partido.jornada.numero}</span>
            </p>
          </div>
        )}

        <p className="text-body-sm text-text-muted">
          Designado el{' '}
          <time dateTime={designadoEn} className="tabular-nums">
            {formatearFechaHoraConAnio(designadoEn)}
          </time>
        </p>

        {!vigente && motivoCambio && (
          <p className="break-words text-body-md text-text-main">
            <span className="text-text-muted">Motivo:</span> «{motivoCambio}»
          </p>
        )}
      </div>
    </li>
  )
}

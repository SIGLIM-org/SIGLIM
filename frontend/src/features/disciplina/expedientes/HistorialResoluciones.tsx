import { Lock } from 'lucide-react'
import { TablaSanciones } from '@/features/disciplina/expedientes/TablaSanciones'
import type { Resolucion } from '@/features/disciplina/expedientes/tipos'
import { formatearFechaHora } from '@/features/temporadas/fechas'

/**
 * Resoluciones del expediente con su artículo, fundamentos y sanciones (RF-062, RF-063). Se muestran sin
 * edición: las resoluciones no se modifican (RF-065).
 */
export function HistorialResoluciones({ resoluciones }: { resoluciones: Resolucion[] }) {
  return (
    <section aria-labelledby="titulo-resoluciones" className="flex flex-col gap-3">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 id="titulo-resoluciones" className="text-headline-md text-text-main">
          Resolución
        </h2>
        <p className="flex items-center gap-1.5 text-body-sm text-text-muted">
          <Lock aria-hidden="true" className="size-3.5 shrink-0" />
          Las resoluciones no se modifican.
        </p>
      </div>
      {resoluciones.map((resolucion) => (
        <article key={resolucion.id} className="flex flex-col gap-4 rounded-lg border border-border bg-surface p-4 sm:p-5">
          <dl className="grid gap-x-6 gap-y-3 sm:grid-cols-2">
            <div className="flex flex-col gap-0.5">
              <dt className="text-label-sm uppercase tracking-wide text-text-muted">Artículo</dt>
              <dd className="text-body-md text-text-main">
                {resolucion.articulo ? (
                  <>
                    <span className="font-mono tabular-nums">Art. {resolucion.articulo.numero}</span> ·{' '}
                    {resolucion.articulo.descripcion}
                  </>
                ) : (
                  'Sin artículo'
                )}
              </dd>
            </div>
            <div className="flex flex-col gap-0.5">
              <dt className="text-label-sm uppercase tracking-wide text-text-muted">Emitida</dt>
              <dd className="font-mono text-mono-data tabular-nums text-text-main">
                {formatearFechaHora(resolucion.resueltaEn)}
              </dd>
            </div>
            <div className="flex flex-col gap-0.5 sm:col-span-2">
              <dt className="text-label-sm uppercase tracking-wide text-text-muted">Fundamentos</dt>
              <dd className="max-w-prose whitespace-pre-line break-words text-body-md text-text-main">
                {resolucion.fundamentos}
              </dd>
            </div>
          </dl>
          {resolucion.sinSancion ? (
            <p className="text-body-md text-text-main">Resuelto sin sanción.</p>
          ) : (
            <TablaSanciones sanciones={resolucion.sanciones} />
          )}
        </article>
      ))}
    </section>
  )
}

import { InsigniaNoOficial } from '@/components/ui/InsigniaNoOficial'
import { EnlaceParametros } from '@/features/competencias/liguilla/EnlaceParametros'
import type { ParametrosLiguilla } from '@/features/competencias/liguilla/tipos'

type Props = {
  parametros: ParametrosLiguilla
  temporadaId: string
  /** Con fase, son los de la versión con que se generó, no los vigentes. */
  generada: boolean
}

/**
 * Parámetros de la liguilla en B-05 (DEC-308): resumen de solo lectura, «No oficial» si son de
 * demostración (DEC-65, DEC-72) y enlace a F-11 para editarlos; no se duplica el modal del prototipo.
 */
export function ResumenParametrosLiguilla({ parametros, temporadaId, generada }: Props) {
  const datos = [
    { termino: 'Clasificados', valor: `${parametros.clasificados} equipos` },
    { termino: 'Formato', valor: parametros.formato === 'PARTIDO_UNICO' ? 'Partido único' : 'Ida y vuelta' },
    { termino: 'Empate', valor: parametros.empatePorPenales ? 'Penales' : 'Sin penales' },
  ]

  return (
    <section
      aria-label="Parámetros de la liguilla"
      className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-4 sm:flex-row sm:items-center sm:justify-between"
    >
      <div className="flex min-w-0 flex-col gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <h3 className="text-headline-sm text-text-main">Parámetros</h3>
          <span className="text-body-sm text-text-muted">
            Versión {parametros.version}
            {generada ? ', con la que se generó' : ', vigente'}
          </span>
          {parametros.esDemo && <InsigniaNoOficial />}
        </div>
        <dl className="flex flex-wrap gap-x-6 gap-y-1 text-body-md">
          {datos.map(({ termino, valor }) => (
            <div key={termino} className="flex gap-1.5">
              <dt className="text-text-muted">{termino}:</dt>
              <dd className="font-medium text-text-main">{valor}</dd>
            </div>
          ))}
        </dl>
      </div>
      <EnlaceParametros temporadaId={temporadaId} />
    </section>
  )
}

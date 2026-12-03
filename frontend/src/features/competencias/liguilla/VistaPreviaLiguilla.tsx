import { useId } from 'react'
import { Eye } from 'lucide-react'
import type { Clasificado, Llave } from '@/features/competencias/liguilla/tipos'

type Props = {
  clasificados: readonly Clasificado[]
  /** Solo la ronda 1, sin `id`. */
  llaves: readonly Llave[]
  /** N de los parámetros vigentes. */
  esperados: number
  /** «Cuartos de final»… */
  primeraRonda: string
}

/**
 * Vista previa de la liguilla sin generar (DEC-304): los clasificados y los cruces de la primera ronda con
 * la tabla actual. El backend la manda vacía si la tabla tiene menos de N equipos o un empate en el corte.
 */
export function VistaPreviaLiguilla({ clasificados, llaves, esperados, primeraRonda }: Props) {
  const id = useId()

  return (
    <section aria-labelledby={`${id}-titulo`} className="flex flex-col gap-4 rounded-lg border border-dashed border-border bg-background p-4">
      <div className="flex items-start gap-2">
        <Eye aria-hidden="true" className="mt-0.5 size-5 shrink-0 text-text-muted" />
        <div>
          <h3 id={`${id}-titulo`} className="text-headline-sm text-text-main">
            Vista previa: así quedaría con la tabla actual
          </h3>
          <p className="mt-0.5 text-body-sm text-text-muted">
            No es la liguilla: puede cambiar mientras la tabla cambie. Se guarda al generarla.
          </p>
        </div>
      </div>

      {clasificados.length === 0 ? (
        <p className="text-body-md text-text-muted">
          Aparece cuando la tabla tenga al menos {esperados} equipos y ningún empate sin resolver en los lugares que
          clasifican.
        </p>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          <div className="flex flex-col gap-2">
            <h4 className="text-label-md text-text-main">Clasificados</h4>
            <table className="w-full border-collapse text-body-md">
              <thead>
                <tr className="border-b-2 border-border text-left text-label-sm uppercase text-text-muted">
                  <th scope="col" className="w-20 py-2 pr-2 font-semibold">
                    Siembra
                  </th>
                  <th scope="col" className="py-2 pr-2 font-semibold">
                    Equipo
                  </th>
                  <th scope="col" className="py-2 text-right font-semibold">
                    Puntos
                  </th>
                </tr>
              </thead>
              <tbody>
                {clasificados.map((clasificado) => (
                  <tr key={clasificado.equipo.id} className="h-10 border-b border-border">
                    <td className="pr-2 font-mono tabular-nums text-text-muted">{clasificado.siembra}</td>
                    <td className="pr-2 text-text-main">{clasificado.equipo.nombre}</td>
                    <td className="text-right font-mono tabular-nums text-text-main">{clasificado.puntos}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="flex flex-col gap-2">
            <h4 className="text-label-md text-text-main">{primeraRonda}</h4>
            <ol className="flex flex-col gap-2">
              {llaves.map((llave) => (
                <li
                  key={`${llave.ronda}-${llave.orden}`}
                  className="flex items-center gap-2 rounded-md border border-border bg-surface px-3 py-2 text-body-md"
                >
                  <span className="font-mono text-mono-data text-text-muted tabular-nums">{llave.equipoA?.siembra}</span>
                  <span className="min-w-0 flex-1 truncate text-text-main">{llave.equipoA?.nombre}</span>
                  <span className="text-body-sm text-text-muted">vs.</span>
                  <span className="min-w-0 flex-1 truncate text-right text-text-main">{llave.equipoB?.nombre}</span>
                  <span className="font-mono text-mono-data text-text-muted tabular-nums">{llave.equipoB?.siembra}</span>
                </li>
              ))}
            </ol>
          </div>
        </div>
      )}
    </section>
  )
}

import { Dices, Equal } from 'lucide-react'
import { Insignia } from '@/components/ui/Insignia'
import { InsigniaCriterio } from '@/features/partidos/tabla/InsigniaCriterio'
import type { FilaTabla } from '@/features/partidos/tabla/tipos'

type Props = {
  filas: readonly FilaTabla[]
  /** Equipos de un empate que persiste después de todos los criterios. */
  empatados: ReadonlySet<string>
  actualizando: boolean
  /** Descripción para lectores de pantalla; la foto guardada explica que es del cierre. */
  caption?: string
}

const formatoEfectividad = new Intl.NumberFormat('es-MX', { minimumFractionDigits: 1, maximumFractionDigits: 1 })

const NUMERO = 'px-2 py-3 text-right font-mono text-mono-data tabular-nums'
const ENCABEZADO = 'px-2 py-2.5 text-right text-label-sm text-text-muted'
/** Columnas que se ocultan en pantallas angostas; quedan Pos, Equipo, PJ, DG, Pts y el indicador. */
const SECUNDARIA = 'hidden md:table-cell'

function diferencia(dg: number): string {
  return dg > 0 ? `+${dg}` : dg < 0 ? `−${Math.abs(dg)}` : '0'
}

/**
 * Tabla calculada del grupo (F-29, H-18.2, RF-049, RF-053, RF-055). PJ a puntos y expulsiones son dato
 * oficial; la efectividad va en su propio grupo de columnas, rotulado «Indicador calculado», con otro
 * fondo, porque no decide posiciones. El orden y la posición son los del backend: aquí no se reordena.
 */
export function TablaGrupo({ filas, empatados, actualizando, caption }: Props) {
  return (
    <div
      className={[
        'overflow-x-auto rounded-lg border border-border bg-surface transition-opacity',
        actualizando ? 'opacity-60' : '',
      ].join(' ')}
    >
      <table aria-busy={actualizando} className="w-full min-w-[20rem] text-left">
        <caption className="sr-only">
          {caption ??
            'Tabla de posiciones: dato oficial de resultados aprobados y un indicador calculado aparte'}
        </caption>
        <thead className="bg-background">
          <tr className="border-b-2 border-border">
            <th scope="col" className="w-12 px-3 py-2.5 text-left text-label-sm text-text-muted">
              <abbr title="Posición" className="no-underline">Pos</abbr>
            </th>
            <th scope="col" className="px-2 py-2.5 text-left text-label-sm text-text-muted">
              Equipo
            </th>
            <th scope="col" className={ENCABEZADO}>
              <abbr title="Partidos jugados" className="no-underline">PJ</abbr>
            </th>
            <th scope="col" className={`${ENCABEZADO} ${SECUNDARIA}`}>
              <abbr title="Partidos ganados" className="no-underline">PG</abbr>
            </th>
            <th scope="col" className={`${ENCABEZADO} ${SECUNDARIA}`}>
              <abbr title="Partidos empatados" className="no-underline">PE</abbr>
            </th>
            <th scope="col" className={`${ENCABEZADO} ${SECUNDARIA}`}>
              <abbr title="Partidos perdidos" className="no-underline">PP</abbr>
            </th>
            <th scope="col" className={`${ENCABEZADO} ${SECUNDARIA}`}>
              <abbr title="Goles a favor" className="no-underline">GF</abbr>
            </th>
            <th scope="col" className={`${ENCABEZADO} ${SECUNDARIA}`}>
              <abbr title="Goles en contra" className="no-underline">GC</abbr>
            </th>
            <th scope="col" className={`${ENCABEZADO} ${SECUNDARIA}`}>
              <abbr title="Expulsiones" className="no-underline">Exp</abbr>
            </th>
            <th scope="col" className={ENCABEZADO}>
              <abbr title="Diferencia de goles" className="no-underline">DG</abbr>
            </th>
            <th scope="col" className={`${ENCABEZADO} text-text-main`}>
              <abbr title="Puntos" className="no-underline">Pts</abbr>
            </th>
            <th scope="col" className={`${ENCABEZADO} border-l border-border bg-info/6 pr-3`}>
              <span className="block text-info-strong">Calculado</span>
              <abbr title="Efectividad: puntos obtenidos entre puntos posibles" className="no-underline">
                Efect.
              </abbr>
            </th>
          </tr>
        </thead>
        <tbody>
          {filas.map((fila) => {
            const empatado = empatados.has(fila.equipo.id)

            return (
              <tr key={fila.equipo.id} className="border-b border-border last:border-b-0 hover:bg-background">
                <td className="px-3 py-3 font-mono text-mono-data tabular-nums text-text-main">{fila.posicion}</td>
                <th scope="row" className="px-2 py-3 text-left font-normal">
                  <span className="block text-label-md text-text-main">{fila.equipo.nombre}</span>
                  {(fila.definidoPor || fila.ordenSorteo !== null || empatado) && (
                    <span className="mt-1 flex flex-wrap gap-1.5">
                      {fila.definidoPor && fila.definidoPor !== 'SORTEO' && (
                        <InsigniaCriterio criterio={fila.definidoPor} equipo={fila.equipo.nombre} />
                      )}
                      {fila.ordenSorteo !== null && (
                        <Insignia variante="neutra" icono={Dices}>
                          Sorteo
                        </Insignia>
                      )}
                      {empatado && (
                        <Insignia variante="advertencia" icono={Equal}>
                          Empate
                        </Insignia>
                      )}
                    </span>
                  )}
                </th>
                <td className={NUMERO}>{fila.pj}</td>
                <td className={`${NUMERO} ${SECUNDARIA}`}>{fila.pg}</td>
                <td className={`${NUMERO} ${SECUNDARIA}`}>{fila.pe}</td>
                <td className={`${NUMERO} ${SECUNDARIA}`}>{fila.pp}</td>
                <td className={`${NUMERO} ${SECUNDARIA}`}>{fila.gf}</td>
                <td className={`${NUMERO} ${SECUNDARIA}`}>{fila.gc}</td>
                <td className={`${NUMERO} ${SECUNDARIA}`}>{fila.expulsiones}</td>
                <td className={NUMERO}>{diferencia(fila.dg)}</td>
                <td className={`${NUMERO} text-body-lg font-semibold text-text-main`}>{fila.puntos}</td>
                <td className={`${NUMERO} border-l border-border bg-info/6 pr-3 text-text-muted`}>
                  {fila.indicadores.efectividad === null ? (
                    <span aria-label="Sin partidos jugados">—</span>
                  ) : (
                    `${formatoEfectividad.format(fila.indicadores.efectividad)} %`
                  )}
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}

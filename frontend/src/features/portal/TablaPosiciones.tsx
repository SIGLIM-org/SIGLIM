import { Equal } from 'lucide-react'
import { Insignia } from '@/components/ui/Insignia'
import { etiquetaCategoriaGrupo, formatearDiferencia } from '@/features/portal/formato'
import type { FilaTablaPublica, TablaPublica } from '@/features/portal/tipos'

type Props = {
  tabla: TablaPublica
}

/** Columnas numéricas de la tabla; las de `ocultable` no se muestran en pantallas pequeñas (DEC-256). */
const columnas: {
  clave: keyof Pick<FilaTablaPublica, 'pj' | 'pg' | 'pe' | 'pp' | 'gf' | 'gc'>
  abreviatura: string
  titulo: string
  ocultable: boolean
}[] = [
  { clave: 'pj', abreviatura: 'PJ', titulo: 'Partidos jugados', ocultable: false },
  { clave: 'pg', abreviatura: 'PG', titulo: 'Partidos ganados', ocultable: true },
  { clave: 'pe', abreviatura: 'PE', titulo: 'Partidos empatados', ocultable: true },
  { clave: 'pp', abreviatura: 'PP', titulo: 'Partidos perdidos', ocultable: true },
  { clave: 'gf', abreviatura: 'GF', titulo: 'Goles a favor', ocultable: true },
  { clave: 'gc', abreviatura: 'GC', titulo: 'Goles en contra', ocultable: true },
]

const OCULTAR_EN_PEQUENO = 'hidden sm:table-cell'

/* Sin alineación: cada columna la agrega para que no compitan dos clases `text-*` en el mismo elemento. */
const clasesEncabezado = 'px-2 py-3 text-label-sm uppercase text-text-muted sm:px-3'
const clasesNumero = 'px-2 py-3 text-right font-mono text-mono-data tabular-nums text-text-main sm:px-3'

/**
 * Tabla de posiciones del grupo (DEC-256): Pos, Equipo, PJ, PG, PE, PP, GF, GC, DG con signo y Pts.
 * En pantallas pequeñas solo quedan Pos, Equipo, PJ, DG y Pts para que a 360 px no haya
 * desplazamiento horizontal (criterio 4 de H-19). Las posiciones compartidas se marcan «Empate»
 * (`calcular_tabla`, DEC-250). Es un indicador calculado (RN-022).
 *
 * Refs: H-19.2, F-04, UI-012, UI-020, RF-084, RN-022, DEC-256
 */
export function TablaPosiciones({ tabla }: Props) {
  const repeticiones = new Map<number, number>()
  for (const { posicion } of tabla.filas) {
    repeticiones.set(posicion, (repeticiones.get(posicion) ?? 0) + 1)
  }

  return (
    <div className="overflow-hidden rounded-lg border border-border bg-surface">
      <table className="w-full border-collapse">
        <caption className="sr-only">
          Tabla de posiciones de {etiquetaCategoriaGrupo(tabla.categoria, tabla.grupo)}
        </caption>
        <thead className="border-b-2 border-border bg-background">
          <tr>
            <th scope="col" className={`${clasesEncabezado} w-12 text-center`}>
              <abbr title="Posición" className="no-underline">
                Pos
              </abbr>
            </th>
            <th scope="col" className={`${clasesEncabezado} text-left`}>
              Equipo
            </th>
            {columnas.map((columna) => (
              <th
                key={columna.clave}
                scope="col"
                className={`${clasesEncabezado} text-right ${columna.ocultable ? OCULTAR_EN_PEQUENO : ''}`}
              >
                <abbr title={columna.titulo} className="no-underline">
                  {columna.abreviatura}
                </abbr>
              </th>
            ))}
            <th scope="col" className={`${clasesEncabezado} text-right`}>
              <abbr title="Diferencia de goles" className="no-underline">
                DG
              </abbr>
            </th>
            <th scope="col" className={`${clasesEncabezado} text-right`}>
              <abbr title="Puntos" className="no-underline">
                Pts
              </abbr>
            </th>
          </tr>
        </thead>
        <tbody>
          {tabla.filas.map((fila) => {
            const empatada = (repeticiones.get(fila.posicion) ?? 0) > 1

            return (
              <tr
                key={fila.equipo.id}
                className="border-b border-border last:border-b-0 hover:bg-background"
              >
                <td className="px-2 py-3 text-center font-mono text-mono-data tabular-nums text-text-main sm:px-3">
                  {fila.posicion}
                </td>
                <th scope="row" className="px-2 py-3 text-left font-normal sm:px-3">
                  <span className="flex flex-wrap items-center gap-x-2 gap-y-1">
                    <span className="text-label-md text-text-main">{fila.equipo.nombre}</span>
                    {empatada && (
                      <Insignia variante="neutra" icono={Equal}>
                        Empate
                      </Insignia>
                    )}
                  </span>
                </th>
                {columnas.map((columna) => (
                  <td
                    key={columna.clave}
                    className={`${clasesNumero} ${columna.ocultable ? OCULTAR_EN_PEQUENO : ''}`}
                  >
                    {fila[columna.clave]}
                  </td>
                ))}
                <td className={clasesNumero}>{formatearDiferencia(fila.dg)}</td>
                <td className={`${clasesNumero} font-bold`}>{fila.puntos}</td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}

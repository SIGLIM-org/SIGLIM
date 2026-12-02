import { Info } from 'lucide-react'
import type { EstadisticaJugador } from '@/features/partidos/estadisticas/tipos'

type Props = {
  filas: readonly EstadisticaJugador[]
}

/** Columnas numéricas del goleo y la disciplina; las de `ocultable` no caben a 360 px. */
const COLUMNAS: readonly {
  clave: keyof Pick<
    EstadisticaJugador,
    'partidos' | 'goles' | 'autogoles' | 'tarjetasAmarillas' | 'tarjetasRojas'
  >
  abreviatura: string
  titulo: string
  ocultable: boolean
}[] = [
  { clave: 'partidos', abreviatura: 'PJ', titulo: 'Partidos jugados', ocultable: false },
  { clave: 'goles', abreviatura: 'G', titulo: 'Goles anotados', ocultable: false },
  { clave: 'autogoles', abreviatura: 'AG', titulo: 'Autogoles (no suman al goleo)', ocultable: true },
  { clave: 'tarjetasAmarillas', abreviatura: 'TA', titulo: 'Tarjetas amarillas', ocultable: true },
  { clave: 'tarjetasRojas', abreviatura: 'TR', titulo: 'Tarjetas rojas', ocultable: true },
]

const OCULTAR_EN_PEQUENO = 'hidden sm:table-cell'

/* Sin alineación: cada columna la agrega para que no compitan dos clases `text-*` en el mismo elemento. */
const clasesEncabezado = 'px-2 py-3 text-label-sm uppercase text-text-muted sm:px-3'
const clasesNumero = 'px-2 py-3 text-right font-mono text-mono-data tabular-nums text-text-main sm:px-3'

/**
 * Goleo y disciplina del grupo (B-17.2, RF-054, RF-055): PJ, goles, autogoles y tarjetas por jugador
 * con el equipo de su alineación. El orden es el del backend (más goles, más partidos y el nombre
 * solo para presentar los iguales): aquí no se reordena.
 */
export function TablaEstadisticasJugador({ filas }: Props) {
  return (
    <div className="overflow-hidden rounded-lg border border-border bg-surface">
      <table className="w-full border-collapse">
        <caption className="sr-only">
          Estadísticas de los jugadores del grupo: partidos, goles, autogoles y tarjetas
        </caption>
        <thead className="border-b-2 border-border bg-background">
          <tr>
            <th scope="col" className={`${clasesEncabezado} text-left`}>
              Jugador
            </th>
            <th scope="col" className={`${clasesEncabezado} text-left ${OCULTAR_EN_PEQUENO}`}>
              Equipo
            </th>
            {COLUMNAS.map((columna) => (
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
          </tr>
        </thead>
        <tbody>
          {filas.map((fila) => (
            <tr
              key={`${fila.registroJugadorId}-${fila.equipo.id}`}
              className="border-b border-border last:border-b-0 hover:bg-background"
            >
              <th scope="row" className="px-2 py-3 text-left font-normal sm:px-3">
                <span className="block text-label-md text-text-main">{fila.jugador}</span>
                {/* El equipo también va bajo el nombre cuando su columna no se ve. */}
                <span className="mt-0.5 block text-body-sm text-text-muted sm:hidden">
                  {fila.equipo.nombre}
                </span>
              </th>
              <td className={`px-2 py-3 text-left text-body-md text-text-muted ${OCULTAR_EN_PEQUENO} sm:px-3`}>
                {fila.equipo.nombre}
              </td>
              {COLUMNAS.map((columna) => (
                <td
                  key={columna.clave}
                  className={`${clasesNumero} ${columna.ocultable ? OCULTAR_EN_PEQUENO : ''}`}
                >
                  {fila[columna.clave]}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/**
 * Aclaración de cómo se calculan las cifras: se repite bajo la tabla porque son indicadores y no
 * dato oficial (RF-055), y porque los autogoles no suman al goleo (DEC-272).
 */
export function NotaEstadisticasJugador() {
  return (
    <p className="flex items-start gap-2 rounded-lg border border-border bg-surface p-3 text-body-sm text-text-muted">
      <Info aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
      <span>
        <span className="font-medium text-text-main">Indicadores calculados.</span> Se obtienen de las
        cédulas arbitrales aprobadas de los partidos finalizados de la fase regular. Los partidos
        cuentan al jugador con el equipo con el que se alineó y los autogoles no suman al goleo; no
        forman parte del dato oficial de la tabla.
      </span>
    </p>
  )
}

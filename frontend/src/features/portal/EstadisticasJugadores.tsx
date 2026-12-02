import { Goal, Info, ShieldCheck } from 'lucide-react'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { useEstadisticasJugadorPublicas } from '@/features/portal/api'
import { etiquetaCategoriaGrupo } from '@/features/portal/formato'
import type { EstadisticaJugadorPublica } from '@/features/portal/tipos'
import { reintentarConsulta } from '@/lib/api/errores'

type Props = {
  grupoId: string
  /** Solo se pide al abrir la pestaña: el portal muestra una vista a la vez. */
  activa?: boolean
}

/** Columnas numéricas del goleo; las de `ocultable` no caben a 360 px (DEC-256). */
const COLUMNAS: readonly {
  clave: keyof Pick<
    EstadisticaJugadorPublica,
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
const clasesEncabezado = 'px-2 py-3 text-label-sm uppercase text-text-muted sm:px-3'
const clasesNumero = 'px-2 py-3 text-right font-mono text-mono-data tabular-nums text-text-main sm:px-3'

/**
 * Goleo y disciplina del grupo en el portal (B-17.2, RF-145, UI-013, DEC-273). Solo aparecen los
 * jugadores con un consentimiento no revocado de difusión: quien no lo dio no se muestra, ni siquiera
 * sin nombre, y el aviso lo dice. Expone nombre y primer apellido, sin identificadores (RNF-012), y
 * las mismas cifras de la consulta interna, en su orden y sin paginar.
 */
export function EstadisticasJugadores({ grupoId, activa = true }: Props) {
  const consulta = useEstadisticasJugadorPublicas(grupoId, { enabled: activa })

  /* Una consulta deshabilitada sigue en `pending`: la pestaña oculta no dibuja su cargador. */
  if (!activa) {
    return null
  }

  if (consulta.isPending) {
    return <EstadoCarga etiqueta="Cargando las estadísticas de los jugadores…" filas={6} columnas={5} />
  }

  if (consulta.isError) {
    return (
      <ErrorConsulta
        error={consulta.error}
        onReintentar={
          reintentarConsulta(0, consulta.error) ? () => void consulta.refetch() : undefined
        }
      />
    )
  }

  const { jugadores } = consulta.data

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-1">
        <h2 className="text-headline-lg text-balance text-text-main">
          Goleo y disciplina · {etiquetaCategoriaGrupo(consulta.data.categoria, consulta.data.grupo)}
        </h2>
        <p className="flex items-start gap-2 text-body-sm text-text-muted">
          <ShieldCheck aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          Solo se muestran los jugadores que autorizaron la difusión de sus datos personales. Quien no
          dio su consentimiento no aparece en esta lista.
        </p>
      </div>

      {jugadores.length === 0 ? (
        <EstadoVacio
          icono={Goal}
          titulo="Ningún jugador de este grupo autorizó la difusión de sus estadísticas"
          descripcion="La lista se publica cuando el jugador o su tutor lo autoriza al registrar su consentimiento."
        />
      ) : (
        <div className="overflow-hidden rounded-lg border border-border bg-surface">
          <table className="w-full border-collapse">
            <caption className="sr-only">
              Goleo y disciplina de {etiquetaCategoriaGrupo(consulta.data.categoria, consulta.data.grupo)}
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
              {/* Sin identificador del jugador (RNF-012), la posición es la única clave única: dos
                  homónimos del mismo equipo comparten nombre y equipo. La lista llega completa y ordenada. */}
              {jugadores.map((fila, posicion) => (
                <tr
                  key={posicion}
                  className="border-b border-border last:border-b-0 hover:bg-background"
                >
                  <th scope="row" className="px-2 py-3 text-left font-normal sm:px-3">
                    <span className="block text-label-md text-text-main">{fila.jugador}</span>
                    <span className="mt-0.5 block text-body-sm text-text-muted sm:hidden">
                      {fila.equipo.nombre}
                    </span>
                  </th>
                  <td
                    className={`px-2 py-3 text-left text-body-md text-text-muted ${OCULTAR_EN_PEQUENO} sm:px-3`}
                  >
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
      )}

      <p className="flex items-start gap-2 text-body-sm text-text-muted">
        <Info aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
        Las cifras son indicadores calculados de las cédulas arbitrales aprobadas; el resultado del
        partido es el dato oficial. Los autogoles no suman al goleo.
      </p>
    </div>
  )
}

import { useId } from 'react'
import { History, ListOrdered, Trophy } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { Insignia } from '@/components/ui/Insignia'
import { useTablaGuardada } from '@/features/partidos/tabla/api'
import { OrdenDesempate } from '@/features/partidos/tabla/OrdenDesempate'
import { ResumenParametros } from '@/features/partidos/tabla/ResumenParametros'
import { TablaGrupo } from '@/features/partidos/tabla/TablaGrupo'
import { formatearFechaHora } from '@/features/publicacion/fechas'
import { reintentarConsulta } from '@/lib/api/errores'

type Props = {
  jornadaId: string
  onVerActual: () => void
}

/**
 * Tabla congelada al cerrar una jornada (F-29, B-16.2, RF-051). Se distingue de la tabla actual con
 * su insignia, la fecha en que se guardó y un aviso de que no cambia si después se corrige un
 * resultado. Es de solo lectura: no ofrece registrar sorteo ni modificar nada.
 */
export function TablaHistorica({ jornadaId, onVerActual }: Props) {
  const id = useId()
  const guardada = useTablaGuardada(jornadaId)

  if (guardada.isPending) {
    return <EstadoCarga etiqueta="Cargando la tabla guardada…" filas={8} columnas={8} />
  }

  if (guardada.isError) {
    return (
      <ErrorConsulta
        error={guardada.error}
        onReintentar={
          reintentarConsulta(0, guardada.error) ? () => void guardada.refetch() : undefined
        }
      />
    )
  }

  const { jornada, generadaEn, tabla } = guardada.data
  const empatados = new Set(
    tabla.empatesPendientes.flatMap(({ equipos }) => equipos.map(({ id: equipo }) => equipo)),
  )

  return (
    <section aria-labelledby={`${id}-titulo`} className="flex flex-col gap-4">
      <div className="flex flex-col gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <Insignia variante="informacion" icono={History}>
            Foto guardada
          </Insignia>
          <span className="text-body-sm text-text-muted">Guardada el {formatearFechaHora(generadaEn)}</span>
        </div>
        <h2 id={`${id}-titulo`} className="text-headline-lg text-text-main">
          Jornada {jornada.numero} · {tabla.categoria.nombre} · Grupo {tabla.grupo.nombre}
        </h2>
        <ResumenParametros temporada={tabla.temporada.nombre} parametros={tabla.parametros} />
      </div>

      <div className="flex flex-col gap-3 rounded-lg border border-info/30 bg-info/8 p-4 sm:flex-row sm:items-start sm:justify-between">
        <div className="flex items-start gap-2">
          <History aria-hidden="true" className="mt-0.5 size-5 shrink-0 text-info-strong" />
          <div>
            <p className="text-label-md text-text-main">
              La tabla quedó congelada al cerrar la jornada {jornada.numero}
            </p>
            <p className="mt-0.5 text-body-sm text-text-main">
              Esta foto conserva las posiciones de ese momento. Si después se corrige un resultado, la foto no
              cambia: la tabla actual se calcula de nuevo con los resultados oficiales vigentes.
            </p>
          </div>
        </div>
        <Button variante="secundario" onClick={onVerActual} className="shrink-0">
          Ver tabla actual
        </Button>
      </div>

      {!tabla.parametros ? (
        <EstadoVacio
          icono={ListOrdered}
          titulo="La temporada no tiene parámetros"
          descripcion="La foto se guardó sin puntos ni criterios de desempate, así que no hay posiciones que mostrar."
        />
      ) : tabla.filas.length === 0 ? (
        <EstadoVacio icono={Trophy} titulo="La foto no tiene equipos" />
      ) : (
        <>
          {tabla.empatesPendientes.length > 0 && (
            <div className="flex flex-col gap-3 rounded-lg border border-border bg-background p-4">
              <div>
                <p className="text-label-md text-text-main">
                  {tabla.empatesPendientes.length === 1
                    ? 'Un empate quedó pendiente al cierre'
                    : `${tabla.empatesPendientes.length} empates quedaron pendientes al cierre`}
                </p>
                <p className="mt-0.5 text-body-sm text-text-muted">
                  La foto conserva ese orden. El sorteo que registra la Presidencia se aplica solo a la tabla
                  actual.
                </p>
              </div>
              <ul className="flex flex-col gap-2">
                {tabla.empatesPendientes.map((empate) => (
                  <li
                    key={empate.posicion}
                    className="rounded-md border border-border bg-surface px-3 py-2 text-body-md text-text-main"
                  >
                    <span className="font-mono tabular-nums">{empate.posicion}.º</span> lugar:{' '}
                    {empate.equipos.map(({ nombre }) => nombre).join(', ')}
                  </li>
                ))}
              </ul>
            </div>
          )}

          <TablaGrupo
            filas={tabla.filas}
            empatados={empatados}
            actualizando={false}
            caption="Tabla de posiciones guardada al cerrar la jornada: foto del momento del cierre, no la tabla actual"
          />

          <OrdenDesempate
            criterios={tabla.parametros.criteriosDesempate}
            nota="PJ a puntos y expulsiones son el dato oficial de la foto. La efectividad (puntos obtenidos entre puntos posibles) es un indicador calculado y no decide posiciones. La tabla actual puede diferir si después se corrigieron resultados."
          />
        </>
      )}
    </section>
  )
}

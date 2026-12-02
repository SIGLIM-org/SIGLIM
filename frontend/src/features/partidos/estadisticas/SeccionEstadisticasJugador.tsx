import { useState } from 'react'
import { Goal, Info, ListOrdered } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { useEstadisticasJugador } from '@/features/partidos/estadisticas/api'
import {
  NotaEstadisticasJugador,
  TablaEstadisticasJugador,
} from '@/features/partidos/estadisticas/TablaEstadisticasJugador'
import { reintentarConsulta } from '@/lib/api/errores'

type Props = {
  grupoId: string
  /** Una consulta por pestaña: la tabla no se pide mientras se ven las estadísticas. */
  activa?: boolean
}

const formatoEntero = new Intl.NumberFormat('es-MX')

/**
 * Pestaña «Jugadores» de las estadísticas del grupo (B-17.2, RF-054, RF-055, RNF-012): goleo y
 * disciplina desde las cédulas aprobadas, en el orden del backend y paginados de 20 en 20. Las filas
 * ya llegan acotadas al ámbito de la sesión (ADR-0007), así que esta pantalla no decide quién se ve.
 */
export function SeccionEstadisticasJugador({ grupoId, activa = true }: Props) {
  const [pagina, setPagina] = useState(0)
  const consulta = useEstadisticasJugador(grupoId, pagina, { enabled: activa })
  const datos = consulta.data

  /* Una consulta deshabilitada sigue en `pending`: la pestaña oculta no dibuja su cargador. */
  if (!activa) {
    return null
  }

  let contenido
  if (!grupoId) {
    contenido = null
  } else if (consulta.isPending) {
    contenido = <EstadoCarga etiqueta="Calculando las estadísticas de los jugadores…" filas={6} columnas={6} />
  } else if (consulta.isError) {
    contenido = (
      <ErrorConsulta
        error={consulta.error}
        onReintentar={
          reintentarConsulta(0, consulta.error) ? () => void consulta.refetch() : undefined
        }
      />
    )
  } else if (datos && datos.totalElementos === 0) {
    contenido = (
      <EstadoVacio
        icono={Goal}
        titulo="Este grupo aún no tiene estadísticas de jugadores"
        descripcion="Se calculan de las cédulas arbitrales aprobadas de los partidos finalizados de la fase regular."
      />
    )
  } else if (datos) {
    contenido = (
      <div className="flex flex-col gap-3">
        <TablaEstadisticasJugador filas={datos.contenido} />

        <div className="flex flex-wrap items-center justify-between gap-2">
          <p className="flex items-center gap-1.5 text-body-sm text-text-muted">
            <ListOrdered aria-hidden="true" className="size-4" />
            {formatoEntero.format(datos.totalElementos)}{' '}
            {datos.totalElementos === 1 ? 'jugador' : 'jugadores'} · ordenados por goles y partidos
          </p>

          {datos.totalPaginas > 1 && (
            <nav aria-label="Páginas de estadísticas de jugadores" className="flex items-center gap-2">
              <span className="font-mono text-body-sm tabular-nums text-text-muted">
                Página {datos.pagina + 1} de {datos.totalPaginas}
              </span>
              <Button
                variante="secundario"
                disabled={datos.pagina === 0}
                onClick={() => setPagina(datos.pagina - 1)}
              >
                Anterior
              </Button>
              <Button
                variante="secundario"
                disabled={datos.pagina + 1 >= datos.totalPaginas}
                onClick={() => setPagina(datos.pagina + 1)}
              >
                Siguiente
              </Button>
            </nav>
          )}
        </div>

        <NotaEstadisticasJugador />
      </div>
    )
  }

  return (
    <section aria-label="Estadísticas de los jugadores" className="flex flex-col gap-3">
      <p className="flex items-start gap-2 text-body-sm text-text-muted">
        <Info aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
        Cada sesión ve solo los jugadores que le corresponden por su ámbito: la liga, los equipos del
        club o la propia persona y los menores bajo su tutela.
      </p>

      {contenido}
    </section>
  )
}

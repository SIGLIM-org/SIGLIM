import { useConteo } from '@/features/inicio/api'
import {
  cumpleRequisito,
  indicadoresVisibles,
  rutaDe,
  type IndicadorPendiente,
  type PermisoInicio,
  type Requisito,
} from '@/features/inicio/indicadores'
import { TarjetaPendiente, type EstadoPendiente } from '@/features/inicio/TarjetaPendiente'
import { useResumenesJornadas, useJornadasDeSemana } from '@/features/arbitraje/designaciones/api'
import { lunesDeInstante } from '@/features/arbitraje/designaciones/fechas'
import { useFechas, useTemporadaActiva } from '@/features/programacion/api'

/** El Programador arma las fechas de la temporada activa (H-32 a H-35). */
export const REQUISITO_PROGRAMACION: Requisito = {
  todos: ['programacion.jornada:EDITAR'],
  ambitos: ['LIGA'],
}

/** La Comisión de Arbitraje designa a los árbitros de la semana (H-14). */
export const REQUISITO_DESIGNACION: Requisito = {
  todos: ['arbitraje.designacion:EDITAR'],
  ambitos: ['LIGA'],
}

type EstadoConsulta = {
  isPending: boolean
  isError: boolean
  refetch: () => unknown
}

function estadoDe(consulta: EstadoConsulta, valor: number | undefined): EstadoPendiente {
  if (consulta.isError) {
    return { tipo: 'error', reintentar: () => void consulta.refetch() }
  }
  if (consulta.isPending || valor === undefined) {
    return { tipo: 'cargando' }
  }

  return { tipo: 'valor', valor }
}

function TarjetaConteo({
  indicador,
  permisos,
}: {
  indicador: IndicadorPendiente
  permisos: readonly PermisoInicio[]
}) {
  const consulta = useConteo(indicador.consulta)

  return (
    <TarjetaPendiente
      titulo={indicador.titulo}
      descripcion={indicador.descripcion}
      ruta={rutaDe(indicador, permisos)}
      estado={estadoDe(consulta, consulta.data)}
    />
  )
}

/**
 * Fechas de la temporada activa que el Programador aún no envía y partidos que la generación dejó
 * sin asignar (DEC-181). Sin temporada activa no hay nada que programar: cero.
 */
function TarjetasProgramacion() {
  const temporada = useTemporadaActiva()
  const temporadaId = temporada.data?.id
  const fechas = useFechas(temporadaId, { habilitada: Boolean(temporadaId) })
  const sinTemporada = temporada.isSuccess && !temporadaId
  const pendientes = (fechas.data?.contenido ?? []).filter(
    (fecha) => fecha.estadoPublicacion !== 'PUBLICADO',
  )

  function estado(valor: number): EstadoPendiente {
    if (sinTemporada) {
      return { tipo: 'valor', valor: 0 }
    }
    if (temporada.isError) {
      return { tipo: 'error', reintentar: () => void temporada.refetch() }
    }

    return estadoDe(fechas, fechas.data ? valor : undefined)
  }

  return (
    <>
      <TarjetaPendiente
        titulo="Fechas por enviar"
        descripcion="Fechas en borrador de la temporada activa."
        ruta="/app/programacion/jornadas"
        estado={estado(pendientes.filter((fecha) => fecha.estadoPublicacion === 'BORRADOR').length)}
      />
      <TarjetaPendiente
        titulo="Partidos sin asignar"
        descripcion="La generación no encontró cancha u horario; cada uno lleva su causa."
        ruta="/app/programacion/jornadas"
        estado={estado(pendientes.reduce((suma, fecha) => suma + fecha.sinAsignar, 0))}
      />
    </>
  )
}

/** Partidos de la semana en curso sin árbitro central designado (UI-025). */
function TarjetaPartidosSinArbitro() {
  const semana = useJornadasDeSemana(lunesDeInstante(new Date().toISOString()))
  const ids = (semana.data?.jornadas ?? []).map(({ jornadaId }) => jornadaId)
  const resumenes = useResumenesJornadas(ids)
  const conError = semana.isError || resumenes.some((resumen) => resumen.isError)
  const cargando = semana.isPending || resumenes.some((resumen) => resumen.isPending)
  const sinCentral = resumenes.reduce(
    (suma, { data }) => suma + (data ? data.avance.partidos - data.avance.conCentral : 0),
    0,
  )

  return (
    <TarjetaPendiente
      titulo="Partidos sin árbitro"
      descripcion="Partidos de esta semana sin árbitro central designado."
      ruta="/app/programacion/designaciones"
      estado={estadoDe(
        {
          isPending: cargando,
          isError: conError,
          refetch: () => {
            void semana.refetch()
            resumenes.forEach((resumen) => void resumen.refetch())
          },
        },
        sinCentral,
      )}
    />
  )
}

/** ¿La sesión tiene al menos un pendiente que mostrar? */
export function tienePendientes(permisos: readonly PermisoInicio[]): boolean {
  return (
    indicadoresVisibles(permisos).length > 0 ||
    cumpleRequisito(permisos, REQUISITO_PROGRAMACION) ||
    cumpleRequisito(permisos, REQUISITO_DESIGNACION)
  )
}

/**
 * Fila de pendientes de F-07 por permiso y ámbito (UI-002, ADR-0007): cada sesión ve la suma de las
 * tarjetas de sus permisos, nunca por el nombre del rol. Cada tarjeta lleva a su trámite.
 */
export function SeccionPendientes({ permisos }: { permisos: readonly PermisoInicio[] }) {
  if (!tienePendientes(permisos)) {
    return null
  }

  return (
    <section aria-labelledby="titulo-pendientes" className="flex flex-col gap-3">
      <h2 id="titulo-pendientes" className="text-headline-md text-text-main">
        Por atender
      </h2>
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        {indicadoresVisibles(permisos).map((indicador) => (
          <TarjetaConteo key={indicador.id} indicador={indicador} permisos={permisos} />
        ))}
        {cumpleRequisito(permisos, REQUISITO_PROGRAMACION) && <TarjetasProgramacion />}
        {cumpleRequisito(permisos, REQUISITO_DESIGNACION) && <TarjetaPartidosSinArbitro />}
      </div>
    </section>
  )
}

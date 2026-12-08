import { fechaEnZona, formatearDiaLargo, minutosEnZona } from '@/features/canchas/fechas'
import { AccesosRapidos } from '@/features/inicio/AccesosRapidos'
import { AvisosRecientes } from '@/features/inicio/AvisosRecientes'
import { clubesDeSesion, tienePermisoEn, type PermisoInicio } from '@/features/inicio/indicadores'
import { ProximasDesignaciones } from '@/features/inicio/ProximasDesignaciones'
import { ProximosPartidos } from '@/features/inicio/ProximosPartidos'
import { ResumenClub } from '@/features/inicio/ResumenClub'
import { ResumenTitulares } from '@/features/inicio/ResumenTitulares'
import { SeccionPendientes } from '@/features/inicio/SeccionPendientes'
import { useEquipos } from '@/features/organizacion/api'
import { useSesionActual } from '@/features/seguridad/ProveedorSesionActual'
import type { Club, Yo } from '@/features/seguridad/tipos'
import { TarjetaAdeudos } from '@/features/tesoreria/TarjetaAdeudos'

/** «Buenos días» hasta las 12:00, «Buenas tardes» hasta las 19:00 y luego «Buenas noches», en la zona de la Liga. */
export function saludo(ahora: number | Date = Date.now()): string {
  const minutos = minutosEnZona(ahora)

  if (minutos < 12 * 60) {
    return 'Buenos días'
  }

  return minutos < 19 * 60 ? 'Buenas tardes' : 'Buenas noches'
}

/** Club de cada asignación con ámbito CLUB; el nombre sale de `GET /yo`. */
function clubesConNombre(yo: Yo): Club[] {
  const nombres = new Map(
    yo.asignaciones.flatMap(({ club }) => (club ? [[club.id, club.nombre] as const] : [])),
  )

  return clubesDeSesion(yo.permisos).map((id) => ({ id, nombre: nombres.get(id) ?? 'Mi club' }))
}

/** Partidos de los equipos del ámbito de club de la sesión (F-08, «Próximos partidos de mis equipos»). */
function ProximosPartidosClub() {
  const equipos = useEquipos({ estado: 'ACTIVO' })

  if (!equipos.data) {
    return null
  }

  return (
    <ProximosPartidos
      titulo="Próximos partidos de mis equipos"
      equipoIds={equipos.data.contenido.map(({ id }) => id)}
    />
  )
}

/** Qué bloques ve la sesión, según sus permisos y ámbitos (ADR-0007), nunca por el nombre del rol. */
export function bloquesDeInicio(permisos: readonly PermisoInicio[], conClubes: boolean) {
  const consultaPartidosLiga =
    tienePermisoEn(permisos, 'partidos.partido:CONSULTAR', ['LIGA']) ||
    tienePermisoEn(permisos, 'programacion.jornada:CONSULTAR', ['LIGA'])

  return {
    miInformacion: tienePermisoEn(permisos, 'registros.registro:CONSULTAR', ['PROPIO']),
    designaciones: tienePermisoEn(permisos, 'arbitraje.designacion:CONSULTAR', ['PROPIO']),
    partidosLiga: consultaPartidosLiga,
    partidosClub:
      !consultaPartidosLiga &&
      conClubes &&
      tienePermisoEn(permisos, 'organizacion.equipo:CONSULTAR', ['CLUB']),
    adeudosClub: conClubes && tienePermisoEn(permisos, 'tesoreria.cobro:CONSULTAR', ['CLUB']),
    adeudosLiga: tienePermisoEn(permisos, 'tesoreria.cobro:CONSULTAR', ['LIGA']),
    avisos: tienePermisoEn(permisos, 'notificaciones.aviso:CONSULTAR'),
  }
}

/**
 * Inicio de la aplicación interna (UI-002, F-07, F-08). Cada sesión ve la suma de los bloques de sus
 * permisos: el resumen de su club (Directiva), los pendientes de cada bandeja de la liga, su
 * información (jugador o tutor), sus designaciones (Árbitro), los próximos partidos, las
 * notificaciones recientes y los accesos a sus pantallas. El backend aplica el ámbito de cada
 * consulta (ADR-0007).
 */
export function PanelInicio() {
  const { yo } = useSesionActual()
  const clubes = clubesConNombre(yo)
  const bloques = bloquesDeInicio(yo.permisos, clubes.length > 0)
  const ahora = Date.now()
  const conColumnaPrincipal =
    bloques.miInformacion || bloques.designaciones || bloques.partidosLiga || bloques.partidosClub

  return (
    <div className="flex flex-col gap-8">
      <header>
        <h1 className="text-display-lg-mobile text-balance text-text-main sm:text-display-lg">
          {saludo(ahora)}, {yo.perfil.nombreMostrado}
        </h1>
        <p className="mt-1 text-body-md text-text-muted">
          <time dateTime={fechaEnZona(ahora)}>{formatearDiaLargo(fechaEnZona(ahora))}</time>
        </p>
      </header>

      {clubes.map((club, indice) => (
        <ResumenClub
          key={club.id}
          club={club}
          permisos={yo.permisos}
          // La tarjeta suma los adeudos de todo el ámbito: va una sola vez, en el primer club.
          adeudos={bloques.adeudosClub && indice === 0 ? <TarjetaAdeudos /> : undefined}
        />
      ))}

      <SeccionPendientes permisos={yo.permisos} />

      {bloques.adeudosLiga && !bloques.adeudosClub && (
        <section aria-label="Resumen de tesorería" className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          <TarjetaAdeudos />
        </section>
      )}

      {(conColumnaPrincipal || bloques.avisos) && (
        <div
          className={`grid items-start gap-6 ${
            conColumnaPrincipal && bloques.avisos ? 'lg:grid-cols-[minmax(0,1fr)_22rem]' : ''
          }`}
        >
          {conColumnaPrincipal && (
            <div className="flex min-w-0 flex-col gap-6">
              {bloques.miInformacion && <ResumenTitulares />}
              {bloques.designaciones && <ProximasDesignaciones />}
              {bloques.partidosLiga && <ProximosPartidos titulo="Próximos partidos de la liga" />}
              {bloques.partidosClub && <ProximosPartidosClub />}
            </div>
          )}
          {bloques.avisos && <AvisosRecientes />}
        </div>
      )}

      <AccesosRapidos permisos={yo.permisos} />
    </div>
  )
}

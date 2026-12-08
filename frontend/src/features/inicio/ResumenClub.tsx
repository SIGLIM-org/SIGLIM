import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { ArrowRight, UserPlus } from 'lucide-react'
import { clasesBoton } from '@/components/ui/estilosBoton'
import { Insignia, type VarianteInsignia } from '@/components/ui/Insignia'
import { useCuotaArbitros } from '@/features/arbitraje/api'
import { useConteo } from '@/features/inicio/api'
import { tienePermisoEn, type PermisoInicio } from '@/features/inicio/indicadores'
import { useEquipos } from '@/features/organizacion/api'
import { useAfiliaciones } from '@/features/organizacion/afiliaciones/api'
import type { EstadoAfiliacion } from '@/features/organizacion/afiliaciones/tipos'
import { RUTA_ALTA_JUGADOR, RUTA_JUGADORES } from '@/features/registros/rutas'
import type { EstadoRegistro } from '@/features/registros/tipos'
import type { Club } from '@/features/seguridad/tipos'

const AFILIACION: Record<EstadoAfiliacion, { variante: VarianteInsignia; texto: string }> = {
  SOLICITADA: { variante: 'advertencia', texto: 'En trámite' },
  APROBADA: { variante: 'exito', texto: 'Aprobada' },
  RECHAZADA: { variante: 'error', texto: 'Rechazada' },
}

const CLUB: PermisoInicio['ambito'][] = ['CLUB']

function TarjetaDato({
  titulo,
  enlace,
  children,
}: {
  titulo: string
  enlace?: { texto: string; ruta: string }
  children: ReactNode
}) {
  return (
    <section className="flex min-h-36 flex-col rounded-lg border border-border bg-surface p-4">
      <h3 className="text-label-md text-text-main">{titulo}</h3>
      <div className="mt-2 flex-1">{children}</div>
      {enlace && (
        <Link
          to={enlace.ruta}
          className="mt-3 inline-flex min-h-11 items-center gap-1.5 self-start text-label-md text-primary hover:text-primary-hover sm:min-h-6"
        >
          {enlace.texto}
          <ArrowRight aria-hidden="true" className="size-4" />
        </Link>
      )}
    </section>
  )
}

function Cifra({ valor, cargando, error }: { valor?: number; cargando: boolean; error: boolean }) {
  if (error) {
    return <span className="text-body-md text-error-strong">No disponible</span>
  }
  if (cargando || valor === undefined) {
    return <span aria-hidden="true" className="inline-block h-5 w-6 animate-pulse rounded bg-border" />
  }

  return <span className="font-mono tabular-nums">{valor}</span>
}

function useConteoRegistros(clubId: string, estado: EstadoRegistro) {
  return useConteo(
    `registros-jugador?${new URLSearchParams({ clubId, estado, orden: 'creadoEn,asc' }).toString()}`,
  )
}

function TarjetaJugadores({ clubId }: { clubId: string }) {
  const filas = [
    { etiqueta: 'activos', consulta: useConteoRegistros(clubId, 'ACTIVO') },
    { etiqueta: 'pendientes de validación', consulta: useConteoRegistros(clubId, 'PENDIENTE_VALIDACION') },
    { etiqueta: 'rechazados', consulta: useConteoRegistros(clubId, 'RECHAZADO') },
  ]

  return (
    <TarjetaDato titulo="Jugadores" enlace={{ texto: 'Ver jugadores', ruta: RUTA_JUGADORES }}>
      <ul className="flex flex-col gap-1 text-body-md text-text-main">
        {filas.map(({ etiqueta, consulta }) => (
          <li key={etiqueta} className="flex items-baseline gap-2">
            <Cifra valor={consulta.data} cargando={consulta.isPending} error={consulta.isError} />
            <span className="text-text-muted">{etiqueta}</span>
          </li>
        ))}
      </ul>
    </TarjetaDato>
  )
}

function TarjetaEquipos({ clubId }: { clubId: string }) {
  const consulta = useEquipos({ clubId, estado: 'ACTIVO' })
  const categorias = [...new Set((consulta.data?.contenido ?? []).map(({ categoria }) => categoria.nombre))]

  return (
    <TarjetaDato titulo="Equipos">
      <p className="text-mono-score text-text-main">
        <Cifra
          valor={consulta.data?.totalElementos}
          cargando={consulta.isPending}
          error={consulta.isError}
        />
      </p>
      {categorias.length > 0 && (
        <ul aria-label="Categorías" className="mt-2 flex flex-wrap gap-1.5">
          {categorias.map((categoria) => (
            <li key={categoria} className="rounded-md bg-background px-2 py-0.5 text-body-sm text-text-main">
              {categoria}
            </li>
          ))}
        </ul>
      )}
    </TarjetaDato>
  )
}

/** Cuota de árbitros del club en la temporada activa (RF-114): indicador calculado, no oficial. */
function TarjetaArbitros({ clubId }: { clubId: string }) {
  const consulta = useCuotaArbitros(clubId)
  const cuota = consulta.data?.cuotaArbitros

  return (
    <TarjetaDato
      titulo="Árbitros presentados"
      enlace={{ texto: 'Ver árbitros', ruta: '/app/programacion/arbitros' }}
    >
      {consulta.isError && <p className="text-body-md text-error-strong">No disponible</p>}
      {consulta.isPending && <Cifra cargando error={false} />}
      {cuota && (
        <div className="flex flex-col items-start gap-2">
          <p className="text-body-md text-text-muted">
            <span className="font-mono text-mono-score tabular-nums text-text-main">
              {cuota.validados}
            </span>{' '}
            de {cuota.requeridos} requeridos
          </p>
          <Insignia variante={cuota.cumple ? 'exito' : 'advertencia'}>
            {cuota.cumple ? 'Cumple cuota' : 'Falta presentar'}
          </Insignia>
        </div>
      )}
    </TarjetaDato>
  )
}

/** Tarjetón más reciente del club que devuelve la bandeja de afiliaciones (F-08). */
function AfiliacionClub({ clubId }: { clubId: string }) {
  const consulta = useAfiliaciones({ pagina: 0, tamano: 20 })
  const afiliacion = consulta.data?.contenido.find((fila) => fila.club.id === clubId)

  if (!afiliacion) {
    return null
  }

  return (
    <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5">
      <Insignia variante={AFILIACION[afiliacion.estado].variante}>
        Afiliación {afiliacion.temporada.nombre} · {AFILIACION[afiliacion.estado].texto}
      </Insignia>
      <span className="font-mono text-mono-data text-text-muted">{afiliacion.folio}</span>
    </div>
  )
}

function EncabezadoClub({ club, conAfiliacion }: { club: Club; conAfiliacion: boolean }) {
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <h2 className="text-headline-lg text-text-main">{club.nombre}</h2>
      {conAfiliacion && <AfiliacionClub clubId={club.id} />}
    </div>
  )
}

type Props = {
  club: Club
  permisos: readonly PermisoInicio[]
  /** Tarjeta de adeudos, que se agrega al final de la fila (F-08). */
  adeudos?: ReactNode
}

/**
 * Resumen del club de F-08 (UI-002) para la Directiva: afiliación, jugadores, equipos, cuota de
 * árbitros y adeudos, con «Registrar jugador» como acción principal (RNF-006). Cada tarjeta exige
 * su permiso en ámbito CLUB; el backend vuelve a filtrar por el club de la asignación (ADR-0007).
 */
export function ResumenClub({ club, permisos, adeudos }: Props) {
  const propios = permisos.filter((permiso) => permiso.clubId === club.id)
  const puede = (codigo: string) => tienePermisoEn(propios, codigo, CLUB)

  return (
    <section aria-label={`Resumen de ${club.nombre}`} className="flex flex-col gap-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <EncabezadoClub club={club} conAfiliacion={puede('organizacion.afiliacion:CAPTURAR')} />
        {puede('registros.registro:EDITAR') && (
          <Link to={RUTA_ALTA_JUGADOR} className={clasesBoton('primario')}>
            <UserPlus aria-hidden="true" className="size-4" />
            Registrar jugador
          </Link>
        )}
      </div>
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        {puede('registros.registro:CONSULTAR') && <TarjetaJugadores clubId={club.id} />}
        {puede('organizacion.equipo:CONSULTAR') && <TarjetaEquipos clubId={club.id} />}
        {(puede('arbitraje.arbitro:CONSULTAR') || puede('arbitraje.arbitro:PROPONER')) && (
          <TarjetaArbitros clubId={club.id} />
        )}
        {adeudos}
      </div>
    </section>
  )
}

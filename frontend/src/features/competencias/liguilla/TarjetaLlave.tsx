import { useId } from 'react'
import { Link } from 'react-router'
import { BadgeCheck, CalendarPlus, Trophy } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { Insignia } from '@/components/ui/Insignia'
import { nombreLlave } from '@/features/competencias/liguilla/etiquetas'
import type { EquipoLlave, Llave } from '@/features/competencias/liguilla/tipos'
import { etiquetaEstadoPartido, varianteEstadoPartido } from '@/features/programacion/etiquetas'
import { formatearFechaHora } from '@/features/publicacion/fechas'

type Props = {
  llave: Llave
  /** Llaves que todavía deben dar el equipo que falta en A o en B (DEC-297). */
  origenes?: { a?: Llave; b?: Llave }
  /** La sesión tiene `programacion.jornada:EDITAR` (DEC-306). */
  puedeProgramar?: boolean
  onProgramar?: (llave: Llave) => void
}

type PropsEquipo = {
  equipo: EquipoLlave | null
  local: boolean
  goles: number | null
  penales: number | null
  ganador: boolean
  origen?: Llave
}

function FilaEquipo({ equipo, local, goles, penales, ganador, origen }: PropsEquipo) {
  return (
    <li
      className={[
        'flex min-h-10 items-center gap-2 rounded-md px-2 py-1.5',
        ganador ? 'bg-success/10' : '',
      ].join(' ')}
    >
      <span className="inline-flex h-6 min-w-6 shrink-0 items-center justify-center rounded-[6px] border border-border bg-background px-1 font-mono text-mono-data text-text-muted tabular-nums">
        {equipo?.siembra ? (
          <>
            <span className="sr-only">Siembra </span>
            {equipo.siembra}
          </>
        ) : (
          <span aria-hidden="true">–</span>
        )}
      </span>

      {equipo ? (
        <span className="flex min-w-0 flex-1 items-baseline gap-1.5">
          <span
            className={[
              'truncate text-body-md',
              ganador ? 'font-semibold text-success-strong' : 'text-text-main',
            ].join(' ')}
          >
            {equipo.nombre}
          </span>
          {local && <span className="shrink-0 text-body-sm text-text-muted">(local)</span>}
        </span>
      ) : (
        <span className="flex min-w-0 flex-1 flex-col">
          <span className="text-body-md text-text-muted">Por definir</span>
          {origen && (
            <span className="text-body-sm text-text-muted">Ganador de la {nombreLlave(origen).toLowerCase()}</span>
          )}
        </span>
      )}

      {ganador && (
        <span className="inline-flex shrink-0 items-center text-success-strong">
          <Trophy aria-hidden="true" className="size-4" />
          <span className="sr-only">Ganador</span>
        </span>
      )}

      {goles !== null && (
        <span className="flex shrink-0 items-baseline gap-1 font-mono tabular-nums">
          <span className={['text-headline-sm', ganador ? 'text-success-strong' : 'text-text-main'].join(' ')}>
            {goles}
          </span>
          {penales !== null && (
            <span className="text-mono-data text-text-muted">
              (<span className="sr-only">penales </span>
              {penales})
            </span>
          )}
        </span>
      )}
    </li>
  )
}

/**
 * Una llave del cuadro de B-05 (DEC-305): equipos con su siembra (A es local), el partido no cancelado con
 * su marcador oficial y penales, y el ganador resaltado con peso, color e ícono con texto. Sin partido, se
 * ofrece programarlo si la llave lo admite (DEC-306).
 */
export function TarjetaLlave({ llave, origenes = {}, puedeProgramar = false, onProgramar }: Props) {
  const id = useId()
  const { partido, ganador, equipoA, equipoB } = llave
  const oficial = partido?.oficial === true
  const enfrentamiento = `${equipoA?.nombre ?? 'Por definir'} vs. ${equipoB?.nombre ?? 'Por definir'}`

  return (
    <article
      aria-labelledby={`${id}-titulo`}
      className="flex flex-col gap-2 rounded-lg border border-border bg-surface p-3"
    >
      <div className="flex min-h-6 flex-wrap items-center justify-between gap-2">
        <h4 id={`${id}-titulo`} className="font-mono text-mono-data text-text-muted">
          {nombreLlave(llave)}
        </h4>
        {partido && (
          <Insignia variante={varianteEstadoPartido[partido.estado]}>{etiquetaEstadoPartido[partido.estado]}</Insignia>
        )}
      </div>

      <ul className="flex flex-col gap-1" aria-label={`Equipos de la ${nombreLlave(llave).toLowerCase()}`}>
        <FilaEquipo
          equipo={equipoA}
          local
          goles={oficial ? (partido?.golesLocal ?? null) : null}
          penales={oficial ? (partido?.penalesLocal ?? null) : null}
          ganador={Boolean(ganador && equipoA && ganador.id === equipoA.id)}
          origen={origenes.a}
        />
        <FilaEquipo
          equipo={equipoB}
          local={false}
          goles={oficial ? (partido?.golesVisitante ?? null) : null}
          penales={oficial ? (partido?.penalesVisitante ?? null) : null}
          ganador={Boolean(ganador && equipoB && ganador.id === equipoB.id)}
          origen={origenes.b}
        />
      </ul>

      {partido && (
        <div className="flex flex-col gap-1 border-t border-border pt-2">
          <p className="text-body-sm text-text-muted">
            <time dateTime={partido.inicio}>{formatearFechaHora(partido.inicio)}</time> · {partido.cancha.nombre}
          </p>
          <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
            {oficial ? (
              <Insignia variante="exito" icono={BadgeCheck}>
                Oficial
              </Insignia>
            ) : (
              <span className="text-body-sm text-text-muted">Sin resultado oficial</span>
            )}
            <Link
              to={`/app/partidos/${partido.id}`}
              aria-label={`Ver partido ${enfrentamiento}`}
              className="inline-flex min-h-11 items-center text-label-md text-primary underline-offset-4 hover:underline focus-visible:underline"
            >
              Ver partido
            </Link>
          </div>
        </div>
      )}

      {!partido && llave.programable && (
        <div className="border-t border-border pt-2">
          {puedeProgramar ? (
            <Button
              variante="secundario"
              icono={CalendarPlus}
              className="w-full"
              aria-label={`Programar partido ${enfrentamiento}`}
              onClick={() => onProgramar?.(llave)}
            >
              Programar partido
            </Button>
          ) : (
            <p className="text-body-sm text-text-muted">Pendiente de programar</p>
          )}
        </div>
      )}
    </article>
  )
}

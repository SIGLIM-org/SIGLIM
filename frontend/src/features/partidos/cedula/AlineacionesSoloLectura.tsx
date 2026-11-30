import { useId } from 'react'
import { Insignia } from '@/components/ui/Insignia'
import type { Cedula, JugadorAlineado } from '@/features/partidos/cedula/tipos'
import type { Referencia } from '@/features/temporadas/tipos'

type Props = {
  cedula: Cedula
}

function ListaJugadores({ titulo, jugadores }: { titulo: string; jugadores: JugadorAlineado[] }) {
  const id = useId()

  if (jugadores.length === 0) {
    return null
  }

  return (
    <div className="flex flex-col gap-1">
      <h4 id={id} className="text-label-sm uppercase tracking-wide text-text-muted">
        {titulo} <span className="font-mono tabular-nums">({jugadores.length})</span>
      </h4>
      <ul aria-labelledby={id} className="flex flex-col divide-y divide-border">
        {jugadores.map((jugador) => (
          <li key={jugador.id} className="flex min-h-11 items-center gap-3 py-2">
            <span className="w-7 shrink-0 text-right font-mono text-mono-data tabular-nums text-text-muted">
              {jugador.numeroPlayera ?? '—'}
            </span>
            <span className="min-w-0 flex-1 break-words text-body-md text-text-main">{jugador.nombre}</span>
            {jugador.categoriaSuperior && <Insignia variante="informacion">Categoría superior</Insignia>}
          </li>
        ))}
      </ul>
    </div>
  )
}

function AlineacionEquipo({ cedula, equipo, lado }: { cedula: Cedula; equipo: Referencia; lado: string }) {
  const id = useId()
  const jugadores = cedula.alineaciones.filter(({ equipoId }) => equipoId === equipo.id)
  const noPresentado = cedula.marcador.noPresentado?.id === equipo.id

  return (
    <section aria-labelledby={id} className="flex min-w-0 flex-col gap-3 rounded-lg border border-border bg-surface p-4">
      <header>
        <p className="text-label-sm uppercase tracking-wide text-text-muted">{lado}</p>
        <h3 id={id} className="break-words text-headline-sm text-text-main">
          {equipo.nombre}
        </h3>
      </header>
      {noPresentado ? (
        <p className="text-body-md text-text-muted">No se presentó: no tiene alineación.</p>
      ) : jugadores.length === 0 ? (
        <p className="text-body-md text-text-muted">Sin jugadores alineados.</p>
      ) : (
        <>
          <ListaJugadores titulo="Titulares" jugadores={jugadores.filter(({ titular }) => titular)} />
          <ListaJugadores titulo="Suplentes" jugadores={jugadores.filter(({ titular }) => !titular)} />
        </>
      )}
    </section>
  )
}

/**
 * Alineaciones de los dos equipos en solo lectura (F-27, H-17.3, DEC-236): titulares y luego suplentes,
 * con su playera y si suben de categoría. Sale de `cedula.alineaciones`, sin pedir
 * `GET /cedulas/{id}/jugadores`, que exige capturar.
 */
export function AlineacionesSoloLectura({ cedula }: Props) {
  const id = useId()

  return (
    <section aria-labelledby={id} className="flex flex-col gap-3">
      <h2 id={id} className="text-headline-md text-text-main">
        Alineaciones
      </h2>
      <div className="grid items-start gap-4 lg:grid-cols-2">
        <AlineacionEquipo cedula={cedula} equipo={cedula.partido.equipoLocal} lado="Local" />
        <AlineacionEquipo cedula={cedula} equipo={cedula.partido.equipoVisitante} lado="Visita" />
      </div>
    </section>
  )
}

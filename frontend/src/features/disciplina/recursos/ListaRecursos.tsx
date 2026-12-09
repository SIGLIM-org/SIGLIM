import { Link } from 'react-router'
import { Gavel } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { Insignia } from '@/components/ui/Insignia'
import { InsigniaNoOficial } from '@/components/ui/InsigniaNoOficial'
import { estadoRecurso, textoDia, textoInstante } from '@/features/disciplina/recursos/etiquetas'
import type { Recurso } from '@/features/disciplina/recursos/tipos'
import { ConPermiso } from '@/features/seguridad/ConPermiso'

type Props = {
  recursos: Recurso[]
  onResolver: (recurso: Recurso) => void
}

/**
 * Recursos del ámbito (UI-017): expediente, club, interposición, plazo con el que se admitió y estado. La
 * acción «Resolver» solo aparece en los recursos en trámite y con `disciplina.recurso:RESOLVER`; el backend
 * vuelve a validar (VAL-015). Una fila por recurso, que en móvil se apila sin desplazamiento horizontal.
 *
 * Refs: B-21.2, RF-067, UI-017
 */
export function ListaRecursos({ recursos, onResolver }: Props) {
  return (
    <ul className="flex flex-col divide-y divide-border rounded-lg border border-border bg-surface">
      {recursos.map((recurso) => {
        const estado = estadoRecurso[recurso.estado]
        return (
          <li
            key={recurso.id}
            aria-label={`Recurso del expediente ${recurso.expediente.folio}`}
            className="grid gap-3 p-4 lg:grid-cols-[minmax(0,1.2fr)_minmax(0,1fr)_minmax(0,1.3fr)_auto_auto] lg:items-center lg:gap-6"
          >
            <div className="flex min-w-0 flex-col gap-0.5">
              <Link
                to={`/app/disciplina/expedientes/${recurso.expediente.id}`}
                aria-label={`Ver el expediente ${recurso.expediente.folio}`}
                className="w-fit font-mono text-label-md text-primary underline-offset-2 hover:underline"
              >
                {recurso.expediente.folio}
              </Link>
              <span className="truncate text-body-md text-text-main">{recurso.club.nombre ?? 'Club'}</span>
            </div>

            <dl className="flex min-w-0 flex-col gap-0.5">
              <dt className="text-label-sm uppercase text-text-muted">Interpuesto</dt>
              <dd className="text-body-md tabular-nums text-text-main">{textoInstante(recurso.interpuestoEn)}</dd>
            </dl>

            <dl className="flex min-w-0 flex-col gap-0.5">
              <dt className="text-label-sm uppercase text-text-muted">Plazo</dt>
              <dd className="flex flex-wrap items-center gap-2 text-body-md text-text-main">
                Hasta el {textoDia(recurso.plazo.fechaLimite)}
                {recurso.plazo.noOficial && <InsigniaNoOficial />}
              </dd>
            </dl>

            <div>
              <Insignia variante={estado.variante} icono={estado.icono}>
                {estado.texto}
              </Insignia>
            </div>

            <div className="flex lg:justify-end">
              {recurso.estado === 'INTERPUESTO' ? (
                <ConPermiso permiso="disciplina.recurso:RESOLVER">
                  <Button
                    variante="secundario"
                    icono={Gavel}
                    aria-label={`Resolver el recurso del expediente ${recurso.expediente.folio}`}
                    onClick={() => onResolver(recurso)}
                  >
                    Resolver
                  </Button>
                </ConPermiso>
              ) : null}
            </div>
          </li>
        )
      })}
    </ul>
  )
}

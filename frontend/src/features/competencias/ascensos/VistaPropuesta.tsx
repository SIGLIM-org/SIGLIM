import { useState } from 'react'
import { CircleCheck, Info, MessageSquareWarning, Scale } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { Insignia } from '@/components/ui/Insignia'
import { InsigniaNoOficial } from '@/components/ui/InsigniaNoOficial'
import { ModalMotivo } from '@/components/ui/ModalMotivo'
import { useResolverPropuesta } from '@/features/competencias/ascensos/api'
import { BloqueMovimientos } from '@/features/competencias/ascensos/BloqueMovimientos'
import { CategoriasOmitidas } from '@/features/competencias/ascensos/CategoriasOmitidas'
import {
  agruparPorCategoria,
  APROBAR_PROPUESTA,
  ESTADOS,
  nombre,
} from '@/features/competencias/ascensos/etiquetas'
import type { DecisionPropuesta, PropuestaMovimiento } from '@/features/competencias/ascensos/tipos'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { useSesionActual } from '@/features/seguridad/ProveedorSesionActual'
import { formatearFechaHora } from '@/features/temporadas/fechas'
import { ApiError } from '@/lib/api/ApiError'

type Props = {
  propuesta: PropuestaMovimiento
}

const MODALES: Record<
  DecisionPropuesta,
  { titulo: string; descripcion: string; confirmar: string; exito: string }
> = {
  VALIDADA: {
    titulo: 'Validar la propuesta',
    descripcion:
      'La propuesta queda validada y es definitiva: ya no se puede observar ni generar otra en esta temporada. Los equipos se mueven al configurar la temporada siguiente. El motivo queda en el historial y la auditoría.',
    confirmar: 'Validar propuesta',
    exito: 'Propuesta validada. Los movimientos se aplicarán al configurar la temporada siguiente.',
  },
  OBSERVADA: {
    titulo: 'Observar la propuesta',
    descripcion:
      'La propuesta queda observada y no se aplica. Quien la generó podrá generar otra cuando se corrija lo que señalas. El motivo queda en el historial y la auditoría.',
    confirmar: 'Observar propuesta',
    exito: 'Propuesta observada. Se puede generar una nueva cuando se corrija lo señalado.',
  },
}

/**
 * Una propuesta de ascensos y descensos (B-04, UI-018): su estado, las reglas [DEMO] con que se calculó, el criterio
 * aplicado a cada equipo, las categorías omitidas y, para quien no la generó, validar u observar con motivo (RF-074).
 */
export function VistaPropuesta({ propuesta }: Props) {
  const { yo } = useSesionActual()
  const resolver = useResolverPropuesta(propuesta.temporada.id)
  const [decision, setDecision] = useState<DecisionPropuesta | null>(null)
  const [mensaje, setMensaje] = useState<string | null>(null)
  const estado = ESTADOS[propuesta.estado]
  const bloques = agruparPorCategoria(propuesta.movimientos)
  const pendiente = propuesta.estado === 'PROPUESTA'
  const laGenereYo = yo.perfil.id === propuesta.generadaPor.id

  const errorResolucion =
    resolver.error instanceof ApiError
      ? resolver.error.problema.detail
      : resolver.error
        ? 'No se pudo guardar la decisión. Revisa tu conexión e inténtalo de nuevo.'
        : null

  const confirmar = (motivo: string) => {
    if (!decision) {
      return
    }
    resolver.mutate(
      { propuestaId: propuesta.id, peticion: { decision, motivo } },
      {
        onSuccess: () => {
          setMensaje(MODALES[decision].exito)
          setDecision(null)
        },
      },
    )
  }

  return (
    <div className="flex flex-col gap-5">
      <section
        aria-labelledby="propuesta-titulo"
        className="flex flex-col gap-4 rounded-lg border border-border bg-surface p-4 sm:p-5"
      >
        <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:justify-between">
          <div className="flex min-w-0 flex-col gap-2">
            <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
              <h2 id="propuesta-titulo" className="text-headline-lg text-text-main">
                Propuesta de {nombre(propuesta.temporada)}
              </h2>
              <Insignia variante={estado.variante} icono={estado.icono}>
                {estado.etiqueta}
              </Insignia>
            </div>
            <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-body-md text-text-main">
              <Scale aria-hidden="true" className="size-4 text-text-muted" />
              <span>
                Suben {propuesta.reglas.equiposAscienden} y bajan {propuesta.reglas.equiposDescienden} por categoría
              </span>
              <span className="font-mono text-mono-data text-text-muted">
                · parámetros v{propuesta.reglas.version}
              </span>
              {propuesta.reglas.esDemo && <InsigniaNoOficial />}
            </p>
          </div>

          {pendiente && (
            <ConPermiso permiso={APROBAR_PROPUESTA}>
              {laGenereYo ? (
                <p className="flex max-w-sm items-start gap-2 rounded-md border border-info/30 bg-info/8 p-3 text-body-sm text-info-strong">
                  <Info aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
                  Tú generaste esta propuesta: la valida u observa otro usuario con el permiso.
                </p>
              ) : (
                <div className="flex flex-col-reverse gap-2 sm:flex-row lg:shrink-0">
                  <Button
                    variante="secundario"
                    icono={MessageSquareWarning}
                    onClick={() => {
                      resolver.reset()
                      setMensaje(null)
                      setDecision('OBSERVADA')
                    }}
                  >
                    Observar
                  </Button>
                  <Button
                    icono={CircleCheck}
                    onClick={() => {
                      resolver.reset()
                      setMensaje(null)
                      setDecision('VALIDADA')
                    }}
                  >
                    Validar propuesta
                  </Button>
                </div>
              )}
            </ConPermiso>
          )}
        </div>

        <dl className="grid gap-x-6 gap-y-3 border-t border-border pt-4 text-body-md sm:grid-cols-2">
          <div className="flex flex-col gap-0.5">
            <dt className="text-label-md text-text-muted">Generada por</dt>
            <dd className="text-text-main">
              {nombre(propuesta.generadaPor)} ·{' '}
              <span className="font-mono text-mono-data">{formatearFechaHora(propuesta.generadaEn)}</span>
            </dd>
          </div>
          {propuesta.validadaPor && propuesta.validadaEn && (
            <div className="flex flex-col gap-0.5">
              <dt className="text-label-md text-text-muted">
                {propuesta.estado === 'VALIDADA' ? 'Validada por' : 'Observada por'}
              </dt>
              <dd className="text-text-main">
                {nombre(propuesta.validadaPor)} ·{' '}
                <span className="font-mono text-mono-data">{formatearFechaHora(propuesta.validadaEn)}</span>
              </dd>
            </div>
          )}
          {propuesta.observaciones && (
            <div className="flex flex-col gap-0.5 sm:col-span-2">
              <dt className="text-label-md text-text-muted">Motivo</dt>
              <dd className="max-w-prose text-text-main">{propuesta.observaciones}</dd>
            </div>
          )}
        </dl>
      </section>

      {mensaje && (
        <p
          role="status"
          className="flex items-start gap-2 rounded-lg border border-success/30 bg-success/8 p-3 text-body-md text-success-strong"
        >
          <CircleCheck aria-hidden="true" className="mt-0.5 size-5 shrink-0" />
          {mensaje}
        </p>
      )}

      <CategoriasOmitidas
        omitidas={propuesta.categoriasOmitidas}
        accion={
          propuesta.estado === 'VALIDADA'
            ? 'La propuesta ya está validada: estas categorías no tendrán ascensos ni descensos en esta temporada.'
            : 'Para incluirlas, resuelve la causa, observa esta propuesta y genera una nueva.'
        }
      />

      {bloques.length === 0 ? (
        <p className="rounded-lg border border-border bg-surface p-4 text-body-md text-text-muted">
          La propuesta no mueve ningún equipo.
        </p>
      ) : (
        bloques.map((bloque) => <BloqueMovimientos key={bloque.categoria.id} bloque={bloque} propuesta={propuesta} />)
      )}

      {decision && (
        <ModalMotivo
          abierto
          titulo={MODALES[decision].titulo}
          descripcion={MODALES[decision].descripcion}
          etiquetaConfirmar={MODALES[decision].confirmar}
          procesando={resolver.isPending}
          error={errorResolucion}
          onCambiar={() => resolver.reset()}
          onConfirmar={confirmar}
          onCancelar={() => setDecision(null)}
        />
      )}
    </div>
  )
}

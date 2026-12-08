import { Link } from 'react-router'
import { ArrowRight, CircleCheck, RotateCw } from 'lucide-react'

export type EstadoPendiente =
  | { tipo: 'cargando' }
  | { tipo: 'error'; reintentar?: () => void }
  | { tipo: 'valor'; valor: number }

type Props = {
  titulo: string
  descripcion: string
  ruta: string
  estado: EstadoPendiente
}

const MARCO = 'flex min-h-36 flex-col rounded-lg border border-border bg-surface p-4'

/**
 * Pendiente de Inicio (F-07): número grande en monoespaciada, nombre del trámite y enlace directo a
 * la pantalla donde se resuelve (RNF-006). Con cero no lleva a ninguna parte y dice «Sin
 * pendientes», con ícono y texto para no depender del color (RNF-008).
 */
export function TarjetaPendiente({ titulo, descripcion, ruta, estado }: Props) {
  const conPendientes = estado.tipo === 'valor' && estado.valor > 0

  const contenido = (
    <>
      <h3 className="text-label-md text-text-main">{titulo}</h3>

      {estado.tipo === 'cargando' && (
        <span role="status" className="mt-2 flex h-8 items-center">
          <span aria-hidden="true" className="h-6 w-10 animate-pulse rounded-md bg-border" />
          <span className="sr-only">Cargando {titulo.toLowerCase()}…</span>
        </span>
      )}

      {estado.tipo === 'valor' && (
        <p
          className={`mt-2 font-mono text-mono-score tabular-nums ${
            conPendientes ? 'text-text-main' : 'text-text-muted'
          }`}
        >
          {estado.valor}
        </p>
      )}

      {estado.tipo === 'error' && (
        <p role="alert" className="mt-2 text-body-md text-error-strong">
          No se pudo consultar.
        </p>
      )}

      <p className="mt-1 text-body-sm text-text-muted">{descripcion}</p>

      <span className="mt-auto pt-3 text-label-md">
        {conPendientes && (
          <span className="inline-flex items-center gap-1.5 text-primary">
            Revisar
            <ArrowRight
              aria-hidden="true"
              className="size-4 transition-transform group-hover:translate-x-0.5"
            />
          </span>
        )}
        {estado.tipo === 'valor' && !conPendientes && (
          <span className="inline-flex items-center gap-1.5 text-success-strong">
            <CircleCheck aria-hidden="true" className="size-4" />
            Sin pendientes
          </span>
        )}
      </span>
    </>
  )

  if (conPendientes) {
    return (
      <Link
        to={ruta}
        className={`${MARCO} group transition-colors hover:border-primary/40 hover:bg-background focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-primary`}
      >
        {contenido}
      </Link>
    )
  }

  return (
    <div className={MARCO}>
      {contenido}
      {estado.tipo === 'error' && estado.reintentar && (
        <button
          type="button"
          onClick={estado.reintentar}
          className="mt-2 inline-flex min-h-11 items-center gap-1.5 self-start text-label-md text-primary hover:text-primary-hover"
        >
          <RotateCw aria-hidden="true" className="size-4" />
          Reintentar
        </button>
      )}
    </div>
  )
}

import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { ArrowRight } from 'lucide-react'

type Props = {
  id: string
  titulo: string
  /** Contexto breve bajo el título, p. ej. el rango de fechas. */
  subtitulo?: string
  /** Enlace a la pantalla completa, a la derecha del título. */
  enlace?: { texto: string; ruta: string }
  children: ReactNode
}

/** Bloque de Inicio: superficie con borde, encabezado y enlace opcional «Ver …» (DESIGN.md, nivel 1). */
export function MarcoSeccion({ id, titulo, subtitulo, enlace, children }: Props) {
  return (
    <section
      aria-labelledby={id}
      className="flex min-w-0 flex-col rounded-lg border border-border bg-surface"
    >
      <header className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1 border-b border-border px-4 py-3">
        <div className="min-w-0">
          <h2 id={id} className="text-headline-sm text-text-main">
            {titulo}
          </h2>
          {subtitulo && <p className="text-body-sm text-text-muted">{subtitulo}</p>}
        </div>
        {enlace && (
          <Link
            to={enlace.ruta}
            className="inline-flex min-h-11 items-center gap-1.5 text-label-md text-primary hover:text-primary-hover sm:min-h-6"
          >
            {enlace.texto}
            <ArrowRight aria-hidden="true" className="size-4" />
          </Link>
        )}
      </header>
      {children}
    </section>
  )
}

/** Mensaje de lista vacía o de error dentro de un {@link MarcoSeccion}. */
export function MensajeSeccion({
  children,
  tono = 'neutro',
}: {
  children: ReactNode
  tono?: 'neutro' | 'error'
}) {
  return (
    <p
      role={tono === 'error' ? 'alert' : undefined}
      className={`px-4 py-6 text-body-md ${tono === 'error' ? 'text-error-strong' : 'text-text-muted'}`}
    >
      {children}
    </p>
  )
}

/** Filas grises mientras carga una lista, sin girar nada a la mitad del contenido. */
export function FilasCargando({ filas = 3, etiqueta }: { filas?: number; etiqueta: string }) {
  return (
    <div role="status" className="flex flex-col gap-3 px-4 py-4">
      <span className="sr-only">{etiqueta}</span>
      {Array.from({ length: filas }, (_, indice) => (
        <span key={indice} aria-hidden="true" className="h-10 animate-pulse rounded-md bg-border/60" />
      ))}
    </div>
  )
}

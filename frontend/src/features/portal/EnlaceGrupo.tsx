import { Link } from 'react-router'
import { ArrowRight } from 'lucide-react'

type Props = {
  /** Página de destino: `/tabla` o `/calendario`. */
  ruta: string
  grupoId: string
  children: string
}

/**
 * Enlace entre la tabla y el calendario del mismo grupo, con el mismo `?grupo=` (B-26.2).
 *
 * Refs: B-26.2, RF-084, RF-085, DEC-281
 */
export function EnlaceGrupo({ ruta, grupoId, children }: Props) {
  return (
    <Link
      to={`${ruta}?grupo=${encodeURIComponent(grupoId)}`}
      className="inline-flex min-h-11 items-center gap-1.5 rounded-md text-label-md text-primary underline-offset-2 hover:underline"
    >
      {children}
      <ArrowRight aria-hidden="true" className="size-4" />
    </Link>
  )
}

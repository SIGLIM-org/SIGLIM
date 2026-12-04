import { Link } from 'react-router'
import { Settings2 } from 'lucide-react'
import { EDITAR_PARAMETROS } from '@/features/competencias/liguilla/etiquetas'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { rutaEstructura } from '@/features/temporadas/pestanas'

/** Enlace a la pestaña Parámetros de F-11, solo para quien los puede editar (DEC-308). */
export function EnlaceParametros({ temporadaId }: { temporadaId: string }) {
  return (
    <ConPermiso permiso={EDITAR_PARAMETROS}>
      <Link
        to={rutaEstructura(temporadaId, 'parametros')}
        className="inline-flex min-h-11 shrink-0 items-center gap-1.5 text-label-md text-primary underline-offset-4 hover:underline focus-visible:underline"
      >
        <Settings2 aria-hidden="true" className="size-4 shrink-0" />
        Editar parámetros en F-11
      </Link>
    </ConPermiso>
  )
}

import { Link } from 'react-router'
import { ArrowRight } from 'lucide-react'
import { MarcoSeccion } from '@/features/inicio/MarcoSeccion'
import { tieneAlgunPermiso, tieneTodosLosPermisos } from '@/features/seguridad/permisos'
import {
  seccionesPermitidas,
  type PermisoMenu,
  type SubseccionApp,
} from '@/layouts/navegacion'

export type AccesoRapido = SubseccionApp & { seccion: string }

/**
 * Pantallas de las secciones del Menú Ejecutivo que la sesión puede abrir, con la misma regla que
 * el menú y la página de cada sección (H-02.4, DEC-69): así Inicio nunca queda vacío para quien
 * administra sin pendientes, como el Administrador general (UI-002).
 */
export function accesosRapidos(permisos: readonly PermisoMenu[]): AccesoRapido[] {
  return seccionesPermitidas(permisos).flatMap(({ nombre, subsecciones = [] }) =>
    subsecciones
      .filter(({ permiso, requiereTodos }) => {
        const codigos = typeof permiso === 'string' ? [permiso] : permiso

        return requiereTodos
          ? tieneTodosLosPermisos(permisos, codigos)
          : tieneAlgunPermiso(permisos, codigos)
      })
      .map((subseccion) => ({ ...subseccion, seccion: nombre })),
  )
}

/** Lista de enlaces a las pantallas permitidas, agrupada visualmente por su sección. */
export function AccesosRapidos({ permisos }: { permisos: readonly PermisoMenu[] }) {
  const accesos = accesosRapidos(permisos)

  if (accesos.length === 0) {
    return null
  }

  return (
    <MarcoSeccion id="titulo-accesos" titulo="Accesos rápidos">
      <ul className="grid gap-x-2 p-2 sm:grid-cols-2 xl:grid-cols-3">
        {accesos.map((acceso) => (
          <li key={acceso.ruta} className="overflow-hidden rounded-md">
            <Link
              to={acceso.ruta}
              className="group flex min-h-11 items-start gap-3 px-4 py-3 transition-colors hover:bg-background focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-primary"
            >
              <span className="min-w-0 flex-1">
                <span className="block text-label-md text-text-main">{acceso.nombre}</span>
                <span className="block text-body-sm text-text-muted">
                  {acceso.seccion} · {acceso.descripcion}
                </span>
              </span>
              <ArrowRight
                aria-hidden="true"
                className="mt-0.5 size-4 shrink-0 text-text-muted transition-transform group-hover:translate-x-0.5 group-hover:text-primary"
              />
            </Link>
          </li>
        ))}
      </ul>
    </MarcoSeccion>
  )
}

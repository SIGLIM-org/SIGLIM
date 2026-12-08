import { useAvisos } from '@/features/notificaciones/api'
import { TarjetaAviso } from '@/features/notificaciones/TarjetaAviso'
import { FilasCargando, MarcoSeccion, MensajeSeccion } from '@/features/inicio/MarcoSeccion'

/** Avisos que muestra Inicio, como en F-07. */
export const AVISOS_EN_INICIO = 5

/**
 * «Notificaciones recientes» de F-07 y «Avisos» de F-08 (UI-002, RF-142): los últimos avisos,
 * leídos o no, con el enlace a F-09. Comparte la consulta con la primera página de F-09.
 */
export function AvisosRecientes() {
  const consulta = useAvisos('TODAS', 0)
  const avisos = consulta.data?.contenido.slice(0, AVISOS_EN_INICIO) ?? []

  return (
    <MarcoSeccion
      id="titulo-avisos-recientes"
      titulo="Notificaciones recientes"
      enlace={{ texto: 'Ver todas', ruta: '/app/notificaciones' }}
    >
      {consulta.isPending && <FilasCargando etiqueta="Cargando notificaciones…" />}
      {consulta.isError && (
        <MensajeSeccion tono="error">No se pudieron cargar las notificaciones.</MensajeSeccion>
      )}
      {consulta.isSuccess && avisos.length === 0 && (
        <MensajeSeccion>
          Sin notificaciones. Aquí aparecen las cédulas, cobros y programaciones que te toca atender.
        </MensajeSeccion>
      )}
      {avisos.length > 0 && (
        <ul className="divide-y divide-border">
          {avisos.map((aviso) => (
            <li key={aviso.id}>
              <TarjetaAviso aviso={aviso} compacto />
            </li>
          ))}
        </ul>
      )}
    </MarcoSeccion>
  )
}

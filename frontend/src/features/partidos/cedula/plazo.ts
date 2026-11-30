const MINUTO = 60_000
const HORA = 60 * MINUTO

function duracion(milisegundos: number): string {
  if (milisegundos < MINUTO) {
    return 'menos de 1 min'
  }
  if (milisegundos < HORA) {
    return `${Math.floor(milisegundos / MINUTO)} min`
  }
  if (milisegundos < 48 * HORA) {
    return `${Math.floor(milisegundos / HORA)} h`
  }
  return `${Math.floor(milisegundos / (24 * HORA))} días`
}

/**
 * Plazo del árbitro para validar la cédula (RF-124, DEC-236): «Quedan 5 h» o «Venció hace 2 días».
 * Se calcula al pintar, sin temporizador (D-09); llegar exactamente al plazo ya es vencido, como el
 * plazo efectivo del backend (`plazo_vence_en <= now()`, DEC-224). Debajo de 1 h cuenta minutos y
 * desde 48 h, días.
 */
export function describirPlazo(plazoVenceEn: string, ahora: number = Date.now()): { vencido: boolean; texto: string } {
  const restante = new Date(plazoVenceEn).getTime() - ahora

  return restante > 0
    ? { vencido: false, texto: `Quedan ${duracion(restante)}` }
    : { vencido: true, texto: `Venció hace ${duracion(-restante)}` }
}

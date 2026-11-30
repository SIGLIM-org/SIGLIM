import { describe, expect, it } from 'vitest'
import { describirPlazo } from '@/features/partidos/cedula/plazo'

const PLAZO = '2031-03-11T12:00:00-06:00'
const enPlazo = Date.parse(PLAZO)
const minutos = (n: number) => n * 60_000

describe('describirPlazo (H-17.3, DEC-236)', () => {
  it('H-17.3 · RF-124: cuenta minutos por debajo de 1 h y horas desde 1 h', () => {
    expect(describirPlazo(PLAZO, enPlazo - minutos(59))).toEqual({ vencido: false, texto: 'Quedan 59 min' })
    expect(describirPlazo(PLAZO, enPlazo - minutos(60))).toEqual({ vencido: false, texto: 'Quedan 1 h' })
    expect(describirPlazo(PLAZO, enPlazo - minutos(30) / 60)).toEqual({ vencido: false, texto: 'Quedan menos de 1 min' })
  })

  it('H-17.3 · RF-124: hasta 47 h cuenta horas y desde 48 h, días', () => {
    expect(describirPlazo(PLAZO, enPlazo - minutos(47 * 60 + 59))).toEqual({ vencido: false, texto: 'Quedan 47 h' })
    expect(describirPlazo(PLAZO, enPlazo - minutos(48 * 60))).toEqual({ vencido: false, texto: 'Quedan 2 días' })
  })

  it('H-17.3 · DEC-224: exactamente en el plazo ya está vencido', () => {
    expect(describirPlazo(PLAZO, enPlazo)).toEqual({ vencido: true, texto: 'Venció hace menos de 1 min' })
  })

  it('H-17.3 · RF-124: después del plazo dice cuánto hace que venció', () => {
    expect(describirPlazo(PLAZO, enPlazo + minutos(59))).toEqual({ vencido: true, texto: 'Venció hace 59 min' })
    expect(describirPlazo(PLAZO, enPlazo + minutos(60))).toEqual({ vencido: true, texto: 'Venció hace 1 h' })
    expect(describirPlazo(PLAZO, enPlazo + minutos(47 * 60))).toEqual({ vencido: true, texto: 'Venció hace 47 h' })
    expect(describirPlazo(PLAZO, enPlazo + minutos(72 * 60))).toEqual({ vencido: true, texto: 'Venció hace 3 días' })
  })
})

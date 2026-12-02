-- =====================================================================================================
-- M-08 · M-11 · Estadísticas de jugador desde las cédulas aprobadas (B-17.1, RF-054, RF-145)
--
-- Motivo: B-17 pide partidos, goles y tarjetas de cada jugador calculados a partir de las cédulas
-- (RF-054), consultables dentro de la aplicación con el ámbito de la sesión y en el portal solo para
-- quien dio consentimiento de difusión (RF-145). La regla del cálculo vive en una sola vista para que
-- la consulta interna y la pública no se separen (DEC-272).
--
-- Efecto:
--   1. v_estadisticas_jugador (security_invoker): una fila por jugador (registro) y equipo de la
--      alineación en cada grupo, con lo que aportan las cédulas APROBADA de partidos FINALIZADO de la fase
--      regular del grupo (mismo alcance que calcular_tabla): partidos jugados (titular, o suplente que
--      entró en una sustitución), goles (GOL), autogoles aparte (AUTOGOL), tarjetas amarillas y rojas
--      [PROPUESTA] DEC-272. Con security_invoker, las políticas de registros_jugador y personas se
--      evalúan con la sesión que consulta: el backend la acota además por ámbito (ADR-0007, ADR-0014).
--      SELECT solo para siglim_app.
--   2. v_publica_estadisticas_jugador: lo mismo para el portal, solo de grupos de temporadas publicadas
--      (no CONFIGURACION) y solo de jugadores con un consentimiento no revocado que incluye la
--      finalidad DIFUSION (RF-145). Expone el nombre y el primer apellido, como v_publica_sanciones, y
--      ningún identificador de la persona ni del registro (RNF-012) [PROPUESTA] DEC-273. Como las demás
--      vistas públicas: sin security_invoker (corre con los permisos de su dueño) y SELECT para
--      siglim_publico y siglim_app. El cálculo se escribe en línea y no sobre v_estadisticas_jugador: una
--      vista con security_invoker comprueba los permisos contra quien consulta aunque se lea desde otra
--      vista, y siglim_publico no lee las tablas base (como en v_publica_estructura). Una prueba de
--      prueba_portal.sql comprueba que las dos vistas dan las mismas cifras.
--   3. Se quitan a siglim_app el INSERT y el UPDATE que dan los privilegios predeterminados: las dos
--      vistas son de solo lectura. No cambia ninguna tabla, política ni dato.
--
-- Regla: no se editan las migraciones ya aplicadas (supabase/README.md, ADR-0004).
-- Refs: B-17.1, RF-054, RF-145, RNF-012, DEC-272, DEC-273, ADR-0007, ADR-0014
-- =====================================================================================================

CREATE VIEW siglim.v_estadisticas_jugador
WITH (security_invoker = true) AS
WITH participaciones AS (
  SELECT j.grupo_id, a.id AS alineacion_id, a.registro_jugador_id, a.equipo_id, a.cedula_id,
         (a.titular OR EXISTS (SELECT 1 FROM siglim.eventos_cedula s
                                WHERE s.tipo = 'SUSTITUCION' AND s.alineacion_entra_id = a.id)) AS jugo
    FROM siglim.alineaciones a
    JOIN siglim.cedulas c ON c.id = a.cedula_id AND c.estado = 'APROBADA'
    JOIN siglim.partidos p ON p.id = c.partido_id AND p.estado = 'FINALIZADO'
    JOIN siglim.jornadas j ON j.id = p.jornada_id AND j.fase_id IS NULL
)
SELECT t.liga_id, ct.temporada_id, pa.grupo_id, pa.equipo_id, e.nombre AS equipo,
       pa.registro_jugador_id, r.persona_id,
       pe.nombre, pe.apellido_paterno, pe.apellido_materno,
       count(DISTINCT pa.cedula_id) FILTER (WHERE pa.jugo)::integer AS partidos,
       count(ev.id) FILTER (WHERE ev.tipo = 'GOL')::integer AS goles,
       count(ev.id) FILTER (WHERE ev.tipo = 'AUTOGOL')::integer AS autogoles,
       count(ev.id) FILTER (WHERE ev.tipo = 'TARJETA_AMARILLA')::integer AS tarjetas_amarillas,
       count(ev.id) FILTER (WHERE ev.tipo = 'TARJETA_ROJA')::integer AS tarjetas_rojas
FROM participaciones pa
JOIN siglim.registros_jugador r ON r.id = pa.registro_jugador_id
JOIN siglim.personas pe ON pe.id = r.persona_id
JOIN siglim.equipos e ON e.id = pa.equipo_id
JOIN siglim.grupos g ON g.id = pa.grupo_id
JOIN siglim.categorias_temporada ct ON ct.id = g.categoria_temporada_id
JOIN siglim.temporadas t ON t.id = ct.temporada_id
LEFT JOIN siglim.eventos_cedula ev ON ev.alineacion_id = pa.alineacion_id AND ev.tipo <> 'SUSTITUCION'
GROUP BY t.liga_id, ct.temporada_id, pa.grupo_id, pa.equipo_id, e.nombre, pa.registro_jugador_id, r.persona_id,
         pe.nombre, pe.apellido_paterno, pe.apellido_materno
-- El suplente que no entró ni tuvo eventos no aparece.
HAVING bool_or(pa.jugo) OR count(ev.id) > 0;

COMMENT ON VIEW siglim.v_estadisticas_jugador IS
  'M-08 · Partidos, goles, autogoles y tarjetas por jugador y equipo de la alineación en cada grupo, desde las cédulas APROBADA de partidos FINALIZADO de la fase regular (RF-054, DEC-272). security_invoker: aplica la RLS de quien consulta.';

REVOKE ALL ON siglim.v_estadisticas_jugador FROM PUBLIC;
REVOKE INSERT, UPDATE ON siglim.v_estadisticas_jugador FROM siglim_app;
GRANT SELECT ON siglim.v_estadisticas_jugador TO siglim_app;

CREATE VIEW siglim.v_publica_estadisticas_jugador AS
WITH participaciones AS (
  SELECT j.grupo_id, a.id AS alineacion_id, a.registro_jugador_id, a.equipo_id, a.cedula_id,
         (a.titular OR EXISTS (SELECT 1 FROM siglim.eventos_cedula s
                                WHERE s.tipo = 'SUSTITUCION' AND s.alineacion_entra_id = a.id)) AS jugo
    FROM siglim.alineaciones a
    JOIN siglim.cedulas c ON c.id = a.cedula_id AND c.estado = 'APROBADA'
    JOIN siglim.partidos p ON p.id = c.partido_id AND p.estado = 'FINALIZADO'
    JOIN siglim.jornadas j ON j.id = p.jornada_id AND j.fase_id IS NULL
)
SELECT t.liga_id, ct.temporada_id, pa.grupo_id, pa.equipo_id, e.nombre AS equipo,
       pe.nombre || ' ' || pe.apellido_paterno AS jugador,
       count(DISTINCT pa.cedula_id) FILTER (WHERE pa.jugo)::integer AS partidos,
       count(ev.id) FILTER (WHERE ev.tipo = 'GOL')::integer AS goles,
       count(ev.id) FILTER (WHERE ev.tipo = 'AUTOGOL')::integer AS autogoles,
       count(ev.id) FILTER (WHERE ev.tipo = 'TARJETA_AMARILLA')::integer AS tarjetas_amarillas,
       count(ev.id) FILTER (WHERE ev.tipo = 'TARJETA_ROJA')::integer AS tarjetas_rojas
FROM participaciones pa
JOIN siglim.registros_jugador r ON r.id = pa.registro_jugador_id
JOIN siglim.personas pe ON pe.id = r.persona_id
JOIN siglim.equipos e ON e.id = pa.equipo_id
JOIN siglim.grupos g ON g.id = pa.grupo_id
JOIN siglim.categorias_temporada ct ON ct.id = g.categoria_temporada_id
JOIN siglim.temporadas t ON t.id = ct.temporada_id AND t.estado <> 'CONFIGURACION'
LEFT JOIN siglim.eventos_cedula ev ON ev.alineacion_id = pa.alineacion_id AND ev.tipo <> 'SUSTITUCION'
WHERE EXISTS (SELECT 1 FROM siglim.consentimientos k
               WHERE k.persona_id = r.persona_id AND k.revocado_en IS NULL
                 AND 'DIFUSION' = ANY (k.finalidades))
GROUP BY t.liga_id, ct.temporada_id, pa.grupo_id, pa.equipo_id, e.nombre, pa.registro_jugador_id, pe.nombre,
         pe.apellido_paterno
HAVING bool_or(pa.jugo) OR count(ev.id) > 0;

COMMENT ON VIEW siglim.v_publica_estadisticas_jugador IS
  'M-11 · Estadísticas de jugador para el portal: solo temporadas publicadas y jugadores con consentimiento no revocado de la finalidad DIFUSION; nombre y primer apellido, sin identificadores de la persona (RF-145, RNF-012, DEC-273).';

REVOKE ALL ON siglim.v_publica_estadisticas_jugador FROM PUBLIC;
REVOKE INSERT, UPDATE ON siglim.v_publica_estadisticas_jugador FROM siglim_app;
GRANT SELECT ON siglim.v_publica_estadisticas_jugador TO siglim_publico, siglim_app;

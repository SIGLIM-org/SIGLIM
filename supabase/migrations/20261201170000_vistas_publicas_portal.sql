-- =====================================================================================================
-- M-11 · Vistas del portal para el calendario, las sanciones y los equipos (B-26.1, DEC-276 a DEC-279)
--
-- Motivo: B-26.1 publica el calendario por grupo (RF-085), las sanciones vigentes (RF-087) y los equipos
-- (RF-088). El rol siglim_publico solo lee vistas v_publica_* (ADR-0014) y a las existentes les falta:
--   - el calendario: las fechas de cada jornada publicada y los descansos, que viven en emparejamientos
--     (equipo_visitante_id NULL) y nunca en partidos (DEC-180); v_publica_programacion solo trae partidos;
--   - las sanciones: el equipo (también el del jugador sancionado), la categoría, los partidos cumplidos
--     y la descripción del artículo;
--   - los equipos: el identificador del club.
--
-- Efecto:
--   1. v_publica_jornadas (nueva): una fila por jornada PUBLICADO de un grupo de temporada que no está en
--      CONFIGURACION, con fecha_inicio y fecha_fin: el primer y el último día entre los días de su fecha
--      de programación y los de sus partidos no cancelados, en la zona de la liga; NULL si no tiene ni
--      fecha ni partidos.
--   2. v_publica_descansos (nueva): el equipo que descansa en cada jornada publicada de la fase regular,
--      del calendario vigente (emparejamientos.vigente) del grupo; la jornada se liga por su fecha de
--      programación (jornadas.fecha_id → fechas_programacion.numero = emparejamientos.numero_fecha). Los
--      descansos solo existen en la fase regular: una jornada de fase final (fase_id no nulo, liguilla de
--      B-25) nunca se cruza con ellos aunque su fecha tenga el mismo número.
--   3. v_publica_sanciones (CREATE OR REPLACE, mismas columnas y en el mismo orden, más seis al final):
--      partidos_cumplidos, articulo_descripcion, equipo_id, equipo, categoria_id y categoria. El equipo de
--      una sanción de JUGADOR es el de su registro en la temporada de la sanción (el vigente o, si ya no
--      hay, el más reciente); el de una de CLUB es NULL. Sigue sin CURP, folio del expediente ni monto
--      (RNF-012, DEC-278) y con la misma regla de nombre y consentimiento (RF-145).
--   4. v_publica_equipos (CREATE OR REPLACE, más club_id al final).
--   5. Las vistas nuevas, como las demás públicas: sin security_invoker (corren con los permisos de su
--      dueño), SELECT para siglim_publico y siglim_app, sin INSERT ni UPDATE. CREATE OR REPLACE conserva
--      los privilegios de las dos vistas existentes.
--   6. No cambia ninguna tabla, política ni dato.
--
-- Regla: no se editan las migraciones ya aplicadas (supabase/README.md, ADR-0004).
-- Refs: B-26.1, RF-085, RF-086, RF-087, RF-088, RF-145, VAL-014, RNF-012, DEC-276 a DEC-279, ADR-0014
-- =====================================================================================================

-- 1. Jornadas publicadas con sus fechas (RF-085, DEC-276) ---------------------------------------------
CREATE VIEW siglim.v_publica_jornadas AS
SELECT j.id AS jornada_id, t.liga_id, t.id AS temporada_id, g.id AS grupo_id, j.numero,
       (j.fase_id IS NOT NULL) AS es_fase_final,
       least((SELECT min(d) FROM unnest(fp.dias) AS d),
             (SELECT min((p.inicio AT TIME ZONE 'America/Mexico_City')::date)
                FROM siglim.partidos p WHERE p.jornada_id = j.id AND p.estado <> 'CANCELADO')) AS fecha_inicio,
       greatest((SELECT max(d) FROM unnest(fp.dias) AS d),
                (SELECT max((p.inicio AT TIME ZONE 'America/Mexico_City')::date)
                   FROM siglim.partidos p WHERE p.jornada_id = j.id AND p.estado <> 'CANCELADO')) AS fecha_fin
FROM siglim.jornadas j
JOIN siglim.grupos g ON g.id = j.grupo_id
JOIN siglim.categorias_temporada ct ON ct.id = g.categoria_temporada_id
JOIN siglim.temporadas t ON t.id = ct.temporada_id
LEFT JOIN siglim.fechas_programacion fp ON fp.id = j.fecha_id
WHERE j.estado_publicacion = 'PUBLICADO' AND t.estado <> 'CONFIGURACION';

COMMENT ON VIEW siglim.v_publica_jornadas IS
  'M-11 · Jornadas PUBLICADAS de temporadas publicadas con su primer y último día (días de su fecha de programación y de sus partidos no cancelados, en la zona de la liga) para el calendario del portal (RF-085, DEC-276).';

REVOKE ALL ON siglim.v_publica_jornadas FROM PUBLIC;
REVOKE INSERT, UPDATE ON siglim.v_publica_jornadas FROM siglim_app;
GRANT SELECT ON siglim.v_publica_jornadas TO siglim_publico, siglim_app;

-- 2. Descansos de las jornadas publicadas (RF-037, RF-085, DEC-276) ----------------------------------
CREATE VIEW siglim.v_publica_descansos AS
SELECT em.id AS emparejamiento_id, t.liga_id, g.id AS grupo_id, j.id AS jornada_id,
       e.id AS equipo_id, e.nombre AS equipo
FROM siglim.emparejamientos em
JOIN siglim.jornadas j ON j.grupo_id = em.grupo_id AND j.estado_publicacion = 'PUBLICADO' AND j.fase_id IS NULL
JOIN siglim.fechas_programacion fp ON fp.id = j.fecha_id AND fp.numero = em.numero_fecha
JOIN siglim.grupos g ON g.id = em.grupo_id
JOIN siglim.categorias_temporada ct ON ct.id = g.categoria_temporada_id
JOIN siglim.temporadas t ON t.id = ct.temporada_id AND t.id = fp.temporada_id
JOIN siglim.equipos e ON e.id = em.equipo_local_id
WHERE em.vigente AND em.equipo_visitante_id IS NULL AND t.estado <> 'CONFIGURACION';

COMMENT ON VIEW siglim.v_publica_descansos IS
  'M-11 · Equipo que descansa en cada jornada PUBLICADA de la fase regular, del calendario vigente del grupo (RF-037, RF-085, DEC-276).';

REVOKE ALL ON siglim.v_publica_descansos FROM PUBLIC;
REVOKE INSERT, UPDATE ON siglim.v_publica_descansos FROM siglim_app;
GRANT SELECT ON siglim.v_publica_descansos TO siglim_publico, siglim_app;

-- 3. Sanciones publicables con equipo, categoría, cumplimiento y artículo (RF-087, DEC-278) ----------
CREATE OR REPLACE VIEW siglim.v_publica_sanciones AS
SELECT s.id AS sancion_id, t.liga_id, s.temporada_id, s.tipo, s.sujeto, s.partidos, s.vigente_desde, s.vigente_hasta,
       CASE s.sujeto
         WHEN 'EQUIPO' THEN e.nombre
         WHEN 'CLUB'   THEN cl.nombre
         ELSE CASE WHEN EXISTS (SELECT 1 FROM siglim.consentimientos k
                                WHERE k.persona_id = s.persona_id AND k.revocado_en IS NULL
                                  AND 'DIFUSION' = ANY (k.finalidades))
                   THEN pe.nombre || ' ' || pe.apellido_paterno
                   ELSE 'Jugador (dato reservado)' END
       END AS sancionado,
       a.numero AS articulo, s.publicada_en,
       s.partidos_cumplidos, a.descripcion AS articulo_descripcion,
       eq.id AS equipo_id, eq.nombre AS equipo, cat.id AS categoria_id, cat.nombre AS categoria
FROM siglim.sanciones s
JOIN siglim.temporadas t ON t.id = s.temporada_id
JOIN siglim.resoluciones r ON r.id = s.resolucion_id
LEFT JOIN siglim.articulos a ON a.id = r.articulo_id
LEFT JOIN siglim.equipos e ON e.id = s.equipo_id
LEFT JOIN siglim.clubes cl ON cl.id = s.club_id
LEFT JOIN siglim.personas pe ON pe.id = s.persona_id
LEFT JOIN LATERAL (
  SELECT rj.equipo_id
    FROM siglim.registros_jugador rj
   WHERE s.sujeto = 'JUGADOR' AND rj.persona_id = s.persona_id AND rj.temporada_id = s.temporada_id
   ORDER BY rj.estado IN ('PENDIENTE_VALIDACION', 'ACTIVO', 'SUSPENDIDO') DESC, rj.alta_en DESC, rj.creado_en DESC
   LIMIT 1) reg ON true
LEFT JOIN siglim.equipos eq ON eq.id = coalesce(s.equipo_id, reg.equipo_id)
LEFT JOIN siglim.grupos g ON g.id = eq.grupo_id
LEFT JOIN siglim.categorias_temporada ct ON ct.id = g.categoria_temporada_id
LEFT JOIN siglim.categorias cat ON cat.id = ct.categoria_id
WHERE s.publicada_en IS NOT NULL AND s.estado = 'VIGENTE';

COMMENT ON VIEW siglim.v_publica_sanciones IS
  'M-11 · Sanciones vigentes autorizadas para difusión; el nombre del jugador solo con consentimiento de la finalidad DIFUSION (RF-068, RF-087, RF-145). Equipo y categoría del sujeto (del jugador, por su registro en la temporada; NULL para un club); sin CURP, folio ni monto (RNF-012, DEC-278).';

-- 4. Equipos con el identificador del club (RF-088, DEC-279) -----------------------------------------
CREATE OR REPLACE VIEW siglim.v_publica_equipos AS
SELECT e.id AS equipo_id, t.liga_id, t.id AS temporada_id, t.nombre AS temporada, cat.id AS categoria_id,
       cat.nombre AS categoria, g.id AS grupo_id, g.nombre AS grupo, e.nombre AS equipo,
       cl.nombre AS club, e.estado, cl.id AS club_id
FROM siglim.equipos e
JOIN siglim.clubes cl ON cl.id = e.club_id
JOIN siglim.grupos g ON g.id = e.grupo_id
JOIN siglim.categorias_temporada ct ON ct.id = g.categoria_temporada_id
JOIN siglim.categorias cat ON cat.id = ct.categoria_id
JOIN siglim.temporadas t ON t.id = ct.temporada_id
WHERE t.estado <> 'CONFIGURACION';

COMMENT ON VIEW siglim.v_publica_equipos IS 'M-11 · Equipos de temporadas activas o cerradas, con su club (RF-088, DEC-279).';

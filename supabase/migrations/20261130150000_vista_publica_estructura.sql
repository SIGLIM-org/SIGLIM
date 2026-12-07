-- =====================================================================================================
-- M-11 · Estructura publicada de la temporada para el portal público (H-19.1, DEC-247)
--
-- Motivo: el portal necesita la temporada vigente con sus categorías (y su orden) y sus grupos para
-- armar los filtros, y saber si los parámetros vigentes son de demostración para el rótulo «no
-- oficial» de la tabla (RF-084, RF-089). El rol siglim_publico no puede leer temporadas,
-- categorias_temporada, categorias, grupos ni parametros_temporada (ADR-0014).
--
-- Efecto:
--   1. v_publica_estructura: una fila por grupo de cada temporada que no está en CONFIGURACION; las
--      categorías de la temporada sin grupos aparecen con grupo NULL (LEFT JOIN). parametros_demo es
--      es_demo de la versión vigente de parametros_temporada (la mayor, misma regla que
--      parametros_vigentes()) y true si la temporada no tiene versión. Sin datos personales.
--      La regla se escribe en línea y no con parametros_vigentes(): los permisos de las funciones que
--      llama una vista se comprueban contra quien consulta, y siglim_publico no las ejecuta.
--   2. Como las demás vistas públicas: sin security_invoker (corre con los permisos de su dueño) y
--      SELECT para siglim_publico y siglim_app. Se quitan a siglim_app el INSERT y el UPDATE que le dan
--      los privilegios predeterminados del esquema: la vista es de solo lectura.
--   3. No cambia ninguna tabla, política ni dato.
--
-- Regla: no se editan las migraciones ya aplicadas (supabase/README.md, ADR-0004).
-- Refs: H-19.1, RF-084, RF-089, VAL-014, RNF-012, DEC-247, ADR-0014
-- =====================================================================================================

CREATE VIEW siglim.v_publica_estructura AS
SELECT t.id AS temporada_id, t.liga_id, t.nombre AS temporada, t.fecha_inicio, t.fecha_fin,
       t.estado AS temporada_estado,
       cat.id AS categoria_id, cat.nombre AS categoria, cat.orden AS categoria_orden, cat.tipo AS categoria_tipo,
       g.id AS grupo_id, g.nombre AS grupo,
       coalesce((SELECT p.es_demo
                   FROM siglim.parametros_temporada p
                  WHERE p.temporada_id = t.id
                  ORDER BY p.version DESC
                  LIMIT 1), true) AS parametros_demo
FROM siglim.temporadas t
LEFT JOIN siglim.categorias_temporada ct ON ct.temporada_id = t.id
LEFT JOIN siglim.categorias cat ON cat.id = ct.categoria_id
LEFT JOIN siglim.grupos g ON g.categoria_temporada_id = ct.id
WHERE t.estado <> 'CONFIGURACION';

COMMENT ON VIEW siglim.v_publica_estructura IS
  'M-11 · Estructura publicada de la temporada: temporadas ACTIVA o CERRADA, sus categorías con su orden, sus grupos y si los parámetros vigentes son de demostración (RF-089, DEC-247).';

REVOKE ALL ON siglim.v_publica_estructura FROM PUBLIC;
REVOKE INSERT, UPDATE ON siglim.v_publica_estructura FROM siglim_app;
GRANT SELECT ON siglim.v_publica_estructura TO siglim_publico, siglim_app;

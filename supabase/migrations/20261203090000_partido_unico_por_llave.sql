-- =====================================================================================================
-- M-10 · Un solo partido activo por llave de la liguilla (B-25.2)
--
-- Motivo: el Programador liga cada partido de la liguilla a su llave al registrarlo
-- (POST /jornadas/{id}/partidos con llaveId, DEC-296) y el avance toma el resultado oficial de ese
-- partido para llenar llaves.ganador_id (DEC-297). Si una llave tuviera dos partidos vivos, no se
-- sabría cuál decide. El servicio lo valida antes (409 DUPLICADO, como el emparejamiento de DEC-180);
-- este índice es la última garantía ante dos altas simultáneas.
--
-- Efecto:
--   1. Índice único parcial ux_partidos_llave_activo sobre partidos (llave_id) para las filas con
--      llave que no están CANCELADO: un partido cancelado no cuenta, así que la llave se puede
--      reprogramar después de cancelar el suyo (nada se borra, RN-020).
--   2. Su comentario no empieza con un código del ERS, así que un 23505 se traduce como
--      409 DUPLICADO, el mismo código con que responde el servicio (convenciones de API §3.2).
--
-- El índice también cubre la llave foránea llave_id para las lecturas de la liguilla (un partido por
-- llave, DEC-299). No cambia columnas, políticas, privilegios ni datos: hasta B-25.1 ningún partido
-- tenía llave_id.
--
-- Regla: no se editan las migraciones ya aplicadas (supabase/README.md, ADR-0004).
-- Refs: B-25.2, RF-080, RN-020, DEC-180, DEC-296, DEC-297, DEC-299
-- =====================================================================================================

CREATE UNIQUE INDEX ux_partidos_llave_activo ON siglim.partidos (llave_id)
  WHERE llave_id IS NOT NULL AND estado <> 'CANCELADO';

COMMENT ON INDEX siglim.ux_partidos_llave_activo IS
  'M-10 · Un solo partido no cancelado por llave de la liguilla (RF-080, DEC-296).';

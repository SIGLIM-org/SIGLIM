-- Propuesta de ascensos y descensos (B-24.1, RF-073 a RF-075, DEC-313, DEC-314): la migración
-- 20261208110000_propuestas_movimiento_validacion.sql. Una sola propuesta pendiente o validada por
-- temporada, la transición PROPUESTA → VALIDADA | OBSERVADA por alguien distinto de quien la generó y con
-- motivo, el detalle inmutable y el permiso nuevo del Programador.
-- Usa los datos de prueba_flujo.sql: la temporada 50...01 con sus parámetros, la categoría «Segunda»
-- (40...02, superior «Primera Fuerza» 40...01), el equipo 60...0a, el Presidente (perfil ...01) y el
-- Programador (perfil ...02). Todo corre en una transacción que se deshace al final.
\o /dev/null
BEGIN;
SET LOCAL ROLE siglim_app;
SELECT prueba.como('30000000-0000-4000-8000-000000000002');   -- Programador

-- Permiso nuevo -----------------------------------------------------------------------------------------
SELECT prueba.verifica(EXISTS (
  SELECT 1 FROM siglim.rol_permisos rp
    JOIN siglim.roles r ON r.id = rp.rol_id
    JOIN siglim.permisos p ON p.id = rp.permiso_id
   WHERE r.codigo = 'PROGRAMADOR' AND p.codigo = 'competencias.propuesta:GENERAR'),
  'DEC-312: el PROGRAMADOR tiene competencias.propuesta:GENERAR');
SELECT prueba.verifica(NOT EXISTS (
  SELECT 1 FROM siglim.rol_permisos rp
    JOIN siglim.roles r ON r.id = rp.rol_id
    JOIN siglim.permisos p ON p.id = rp.permiso_id
   WHERE r.codigo = 'PRESIDENTE' AND p.codigo = 'competencias.propuesta:GENERAR'),
  'DEC-314: el PRESIDENTE valida, pero no genera la propuesta');
SELECT prueba.verifica(EXISTS (
  SELECT 1 FROM siglim.pares_incompatibles pi
    JOIN siglim.permisos a ON a.id = pi.permiso_a_id
    JOIN siglim.permisos b ON b.id = pi.permiso_b_id
   WHERE ARRAY[a.codigo, b.codigo] @> ARRAY['competencias.propuesta:GENERAR', 'competencias.propuesta:APROBAR']::varchar[]),
  'DEC-314: generar y aprobar la propuesta son un par incompatible');

-- Generación --------------------------------------------------------------------------------------------
SELECT prueba.espera_error($$INSERT INTO siglim.propuestas_movimiento (temporada_id, parametros_id)
  SELECT '50000000-0000-4000-8000-000000000001', id FROM siglim.parametros_temporada
   WHERE temporada_id = '50000000-0000-4000-8000-000000000001' LIMIT 1$$, 'generada_por');

INSERT INTO siglim.propuestas_movimiento (id, temporada_id, parametros_id, generada_por)
SELECT 'b4000000-0000-4000-8000-000000000001', '50000000-0000-4000-8000-000000000001', p.id,
       '30000000-0000-4000-8000-000000000002'
  FROM siglim.parametros_vigentes('50000000-0000-4000-8000-000000000001') p;
INSERT INTO siglim.propuesta_movimiento_detalle (id, propuesta_id, equipo_id, tipo, categoria_origen_id,
                                                 categoria_destino_id, posicion_final, excluido, motivo_exclusion)
VALUES ('b4100000-0000-4000-8000-000000000001', 'b4000000-0000-4000-8000-000000000001',
        '60000000-0000-4000-8000-00000000000a', 'ASCENSO', '40000000-0000-4000-8000-000000000002',
        '40000000-0000-4000-8000-000000000001', 1, true, 'Tiene adeudos pendientes o vencidos');

SELECT prueba.espera_error($$INSERT INTO siglim.propuestas_movimiento (temporada_id, parametros_id, generada_por)
  SELECT temporada_id, parametros_id, generada_por FROM siglim.propuestas_movimiento
   WHERE id = 'b4000000-0000-4000-8000-000000000001'$$, 'ux_propuestas_movimiento_vigente');
SELECT prueba.espera_error($$INSERT INTO siglim.propuestas_movimiento (temporada_id, parametros_id, generada_por,
                                                                    estado, validada_por, validada_en, observaciones)
  SELECT temporada_id, parametros_id, generada_por, 'OBSERVADA', generada_por, now(), 'Observada por quien la generó'
    FROM siglim.propuestas_movimiento WHERE id = 'b4000000-0000-4000-8000-000000000001'$$,
  'ck_propuestas_validador_distinto');
SELECT prueba.espera_error($$INSERT INTO siglim.propuestas_movimiento (temporada_id, parametros_id, generada_por,
                                                                    estado)
  SELECT temporada_id, parametros_id, generada_por, 'OBSERVADA'
    FROM siglim.propuestas_movimiento WHERE id = 'b4000000-0000-4000-8000-000000000001'$$,
  'ck_propuestas_resolucion');

-- El detalle no cambia ----------------------------------------------------------------------------------
SELECT prueba.espera_error($$UPDATE siglim.propuesta_movimiento_detalle SET excluido = false, motivo_exclusion = NULL
  WHERE id = 'b4100000-0000-4000-8000-000000000001'$$, 'RNF-015');
SELECT prueba.espera_error($$DELETE FROM siglim.propuesta_movimiento_detalle
  WHERE id = 'b4100000-0000-4000-8000-000000000001'$$, 'permission denied');
RESET ROLE;   -- el dueño del esquema sí puede borrar: lo detiene el trigger
SELECT prueba.espera_error($$DELETE FROM siglim.propuesta_movimiento_detalle
  WHERE id = 'b4100000-0000-4000-8000-000000000001'$$, 'RNF-015');
SELECT prueba.espera_error($$DELETE FROM siglim.propuestas_movimiento
  WHERE id = 'b4000000-0000-4000-8000-000000000001'$$, 'RNF-015');
SET LOCAL ROLE siglim_app;

-- Resolución --------------------------------------------------------------------------------------------
SELECT prueba.espera_error($$UPDATE siglim.propuestas_movimiento
     SET estado = 'VALIDADA', validada_por = generada_por, validada_en = now(), observaciones = 'Validada por el mismo'
   WHERE id = 'b4000000-0000-4000-8000-000000000001'$$, 'RF-074');
SELECT prueba.espera_error($$UPDATE siglim.propuestas_movimiento
     SET estado = 'VALIDADA', validada_por = '30000000-0000-4000-8000-000000000001', validada_en = now(),
         observaciones = 'Corta'
   WHERE id = 'b4000000-0000-4000-8000-000000000001'$$, 'RN-021');
SELECT prueba.espera_error($$UPDATE siglim.propuestas_movimiento
     SET parametros_id = parametros_id, estado = 'VALIDADA', generada_por = '30000000-0000-4000-8000-000000000001',
         validada_por = '30000000-0000-4000-8000-000000000003', validada_en = now(),
         observaciones = 'Cambia quién la generó'
   WHERE id = 'b4000000-0000-4000-8000-000000000001'$$, 'RNF-015');
SELECT prueba.espera_error($$UPDATE siglim.propuestas_movimiento
     SET estado = 'VALIDADA', categorias_omitidas = '[{"codigo": "RF-070"}]',
         validada_por = '30000000-0000-4000-8000-000000000001', validada_en = now(),
         observaciones = 'Cambia las categorías omitidas'
   WHERE id = 'b4000000-0000-4000-8000-000000000001'$$, 'RNF-015');
SELECT prueba.espera_error($$INSERT INTO siglim.propuestas_movimiento (temporada_id, parametros_id, generada_por,
       categorias_omitidas)
  SELECT temporada_id, parametros_id, generada_por, '{"codigo": "RF-070"}'
    FROM siglim.propuestas_movimiento WHERE id = 'b4000000-0000-4000-8000-000000000001'$$,
  'ck_propuestas_omitidas');

SELECT prueba.como('30000000-0000-4000-8000-000000000001');   -- Presidente
UPDATE siglim.propuestas_movimiento
   SET estado = 'OBSERVADA', validada_por = '30000000-0000-4000-8000-000000000001', validada_en = now(),
       observaciones = 'Falta revisar los adeudos del club Atlético'
 WHERE id = 'b4000000-0000-4000-8000-000000000001';
SELECT prueba.verifica(
  (SELECT estado = 'OBSERVADA' AND validada_por = '30000000-0000-4000-8000-000000000001'
     FROM siglim.propuestas_movimiento WHERE id = 'b4000000-0000-4000-8000-000000000001'),
  'RF-074: el Presidente observa la propuesta del Programador con motivo');
SELECT prueba.espera_error($$UPDATE siglim.propuestas_movimiento
     SET estado = 'VALIDADA', observaciones = 'Ahora sí se valida la propuesta'
   WHERE id = 'b4000000-0000-4000-8000-000000000001'$$, 'RF-074');

-- Una observada no cuenta: se genera otra y se valida ---------------------------------------------------
SELECT prueba.como('30000000-0000-4000-8000-000000000002');   -- Programador
INSERT INTO siglim.propuestas_movimiento (id, temporada_id, parametros_id, generada_por)
SELECT 'b4000000-0000-4000-8000-000000000002', temporada_id, parametros_id, generada_por
  FROM siglim.propuestas_movimiento WHERE id = 'b4000000-0000-4000-8000-000000000001';
SELECT prueba.como('30000000-0000-4000-8000-000000000001');   -- Presidente
UPDATE siglim.propuestas_movimiento
   SET estado = 'VALIDADA', validada_por = '30000000-0000-4000-8000-000000000001', validada_en = now(),
       observaciones = 'Coincide con la tabla final de la temporada'
 WHERE id = 'b4000000-0000-4000-8000-000000000002';
SELECT prueba.espera_error($$INSERT INTO siglim.propuestas_movimiento (temporada_id, parametros_id, generada_por)
  SELECT temporada_id, parametros_id, generada_por FROM siglim.propuestas_movimiento
   WHERE id = 'b4000000-0000-4000-8000-000000000002'$$, 'ux_propuestas_movimiento_vigente');
SELECT prueba.verifica(
  (SELECT count(*) = 2 FROM siglim.propuestas_movimiento WHERE temporada_id = '50000000-0000-4000-8000-000000000001'),
  'DEC-313: la observada se conserva junto a la validada');
ROLLBACK;
\o

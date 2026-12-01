-- Prueba de regresión: toda función del esquema siglim fija su search_path.
-- Evita que vuelva el aviso 0011 del asesor de seguridad de Supabase («function_search_path_mutable»)
-- al agregar funciones en migraciones futuras. Refs: RNF-013, ADR-0014.
DO $$
DECLARE
  v_sin_search_path text;
  v_total integer;
BEGIN
  SELECT count(*),
         string_agg(p.proname || '(' || pg_get_function_identity_arguments(p.oid) || ')', ', ')
           FILTER (WHERE NOT EXISTS (SELECT 1 FROM unnest(coalesce(p.proconfig, '{}')) c
                                     WHERE c LIKE 'search_path=%'))
    INTO v_total, v_sin_search_path
  FROM pg_proc p
  JOIN pg_namespace n ON n.oid = p.pronamespace
  WHERE n.nspname = 'siglim' AND p.prokind IN ('f', 'p');

  IF v_sin_search_path IS NOT NULL THEN
    RAISE EXCEPTION 'Funciones de siglim sin search_path fijo: %', v_sin_search_path;
  END IF;
  RAISE NOTICE 'OK  RNF-013: las % funciones de siglim fijan search_path', v_total;
END $$;

-- Identidad global por CURP (H-09.1, DEC-78). Usa los datos de prueba_flujo.sql: la Directiva B
-- (perfil ...06) no ve por RLS a Juan (21...01) ni a Mario (21...02), creados por la Directiva A.
\o /dev/null
SELECT prueba.verifica(
  (SELECT bool_and(p.prosecdef) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'siglim' AND p.proname IN ('persona_por_curp', 'es_menor', 'es_tutor_vigente')),
  'DEC-78: persona_por_curp, es_menor y es_tutor_vigente son SECURITY DEFINER');
SELECT prueba.verifica(
  NOT has_function_privilege('siglim_publico', 'siglim.persona_por_curp(text)', 'EXECUTE')
  AND NOT has_function_privilege('siglim_publico', 'siglim.es_tutor_vigente(uuid, uuid)', 'EXECUTE')
  AND has_function_privilege('siglim_app', 'siglim.persona_por_curp(text)', 'EXECUTE'),
  'DEC-78: solo siglim_app ejecuta las funciones de identidad');

BEGIN;
SET LOCAL ROLE siglim_app;
SELECT prueba.como('30000000-0000-4000-8000-000000000006');   -- Directiva B
SELECT prueba.verifica((SELECT count(*) FROM siglim.personas WHERE id = '21000000-0000-4000-8000-000000000001') = 0,
  'RNF-012: la directiva B sigue sin ver por RLS a la persona del club A');
SELECT prueba.verifica((SELECT id FROM siglim.persona_por_curp('JUGA950505HMNRRE05')) = '21000000-0000-4000-8000-000000000001',
  'DEC-78: persona_por_curp encuentra la CURP aunque RLS no muestre a la persona');
SELECT prueba.verifica(NOT EXISTS (SELECT 1 FROM siglim.persona_por_curp('JUGA950505HMNRRE0')),
  'DEC-78: persona_por_curp no encuentra una CURP incompleta');
SELECT prueba.verifica(siglim.es_menor('21000000-0000-4000-8000-000000000002') IS TRUE,
  'RN-055: es_menor ve a un menor de otro club');
SELECT prueba.verifica(siglim.es_menor('21000000-0000-4000-8000-000000000001') IS FALSE,
  'RN-055: es_menor distingue a un adulto de otro club');
SELECT prueba.verifica(siglim.es_menor(gen_random_uuid()) IS NULL,
  'DEC-78: es_menor devuelve NULL si la persona no existe');
INSERT INTO siglim.tutelas (menor_id, tutor_id, parentesco, creado_por) VALUES
  ('21000000-0000-4000-8000-000000000002', '21000000-0000-4000-8000-000000000003', 'Padre', '30000000-0000-4000-8000-000000000006');
SELECT prueba.verifica(siglim.es_tutor_vigente('21000000-0000-4000-8000-000000000002', '21000000-0000-4000-8000-000000000003'),
  'VAL-025: es_tutor_vigente reconoce la tutela vigente');
SELECT prueba.verifica(NOT siglim.es_tutor_vigente('21000000-0000-4000-8000-000000000002', '21000000-0000-4000-8000-000000000001'),
  'VAL-025: es_tutor_vigente rechaza a quien no es tutor');
RESET ROLE;   -- la directiva B no puede editar la tutela de un menor que no ve (tutelas_editar)
UPDATE siglim.tutelas SET vigente = false
 WHERE menor_id = '21000000-0000-4000-8000-000000000002' AND tutor_id = '21000000-0000-4000-8000-000000000003';
SET LOCAL ROLE siglim_app;
SELECT prueba.verifica(NOT siglim.es_tutor_vigente('21000000-0000-4000-8000-000000000002', '21000000-0000-4000-8000-000000000003'),
  'VAL-025: es_tutor_vigente ignora una tutela que ya no está vigente');
ROLLBACK;

SELECT prueba.verifica(
  (SELECT es_demo AND version = 'v1' AND finalidades = ARRAY['REGISTRO_DEPORTIVO', 'DIFUSION']
     FROM siglim.avisos_privacidad
    WHERE liga_id = 'a0000000-0000-4000-8000-000000000001' AND tipo = 'SIMPLIFICADO' AND version = 'v1'),
  'DEC-74: aviso v1 SIMPLIFICADO de demostración con sus finalidades');

-- Alta de un registro (H-09.2, DEC-88 a DEC-90). Usa los datos de prueba_flujo.sql: Juan (21...01) y
-- Mario (21...02, menor sin tutela) están registrados en «Atlético A Segunda» del club A; la
-- Directiva B (perfil ...06) no los ve por RLS.
SELECT prueba.verifica(
  (SELECT bool_and(p.prosecdef) AND count(*) = 2 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'siglim' AND p.proname IN ('registros_en_temporada', 'requisitos_menor')),
  'DEC-90: registros_en_temporada y requisitos_menor son SECURITY DEFINER');
SELECT prueba.verifica(
  has_function_privilege('siglim_app', 'siglim.registros_en_temporada(uuid, uuid)', 'EXECUTE')
  AND has_function_privilege('siglim_app', 'siglim.requisitos_menor(uuid)', 'EXECUTE')
  AND NOT has_function_privilege('siglim_publico', 'siglim.registros_en_temporada(uuid, uuid)', 'EXECUTE')
  AND NOT has_function_privilege('siglim_publico', 'siglim.requisitos_menor(uuid)', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'siglim.registros_en_temporada(uuid, uuid)', 'EXECUTE')
  AND NOT has_function_privilege('authenticated', 'siglim.requisitos_menor(uuid)', 'EXECUTE'),
  'DEC-90: solo siglim_app ejecuta registros_en_temporada y requisitos_menor');
SELECT prueba.verifica(
  obj_description('siglim.ux_registros_activo'::regclass, 'pg_class') LIKE 'VAL-017:%',
  'DEC-90: ux_registros_activo documenta VAL-017 para traducir su 23505');

-- Renovación y transferencia (B-06, DEC-146): la función que enlaza el registro anterior es de
-- lectura mínima y solo la ejecuta el backend.
SELECT prueba.verifica(
  (SELECT bool_and(p.prosecdef) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'siglim' AND p.proname = 'registro_anterior'),
  'DEC-146: registro_anterior es SECURITY DEFINER');
SELECT prueba.verifica(
  has_function_privilege('siglim_app', 'siglim.registro_anterior(uuid, uuid)', 'EXECUTE')
  AND NOT has_function_privilege('siglim_publico', 'siglim.registro_anterior(uuid, uuid)', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'siglim.registro_anterior(uuid, uuid)', 'EXECUTE'),
  'DEC-146: solo siglim_app ejecuta registro_anterior');

BEGIN;
SET LOCAL ROLE siglim_app;
SELECT prueba.como('30000000-0000-4000-8000-000000000006');   -- Directiva B
SELECT prueba.verifica(
  (SELECT count(*) = 1 AND bool_and(equipo_nombre = 'Atlético A Segunda' AND club_nombre = 'Club Atlético A')
     FROM siglim.registros_en_temporada('21000000-0000-4000-8000-000000000001', '50000000-0000-4000-8000-000000000001')),
  'VAL-017: registros_en_temporada nombra club y equipo aunque RLS no muestre el registro');
SELECT prueba.verifica(NOT EXISTS (SELECT 1 FROM siglim.registros_en_temporada(gen_random_uuid(), '50000000-0000-4000-8000-000000000001')),
  'VAL-017: registros_en_temporada no devuelve nada a una persona sin registros');
SELECT prueba.verifica(
  (SELECT NOT tiene_tutor_vigente AND NOT tiene_consentimiento FROM siglim.requisitos_menor('21000000-0000-4000-8000-000000000002')),
  'VAL-025: requisitos_menor sin tutela ni consentimiento');
INSERT INTO siglim.tutelas (menor_id, tutor_id, parentesco, creado_por) VALUES
  ('21000000-0000-4000-8000-000000000002', '21000000-0000-4000-8000-000000000003', 'Padre', '30000000-0000-4000-8000-000000000006');
SELECT prueba.verifica(
  (SELECT tiene_tutor_vigente AND NOT tiene_consentimiento FROM siglim.requisitos_menor('21000000-0000-4000-8000-000000000002')),
  'VAL-025: requisitos_menor con tutor vigente pero sin consentimiento');
INSERT INTO siglim.consentimientos (persona_id, otorgado_por_id, aviso_id, finalidades, registrado_por)
SELECT '21000000-0000-4000-8000-000000000002', '21000000-0000-4000-8000-000000000003', id,
       ARRAY['REGISTRO_DEPORTIVO'], '30000000-0000-4000-8000-000000000006'
  FROM siglim.avisos_privacidad
 WHERE liga_id = 'a0000000-0000-4000-8000-000000000001' AND tipo = 'SIMPLIFICADO' AND version = 'v1';
SELECT prueba.verifica(
  (SELECT tiene_tutor_vigente AND tiene_consentimiento FROM siglim.requisitos_menor('21000000-0000-4000-8000-000000000002')),
  'VAL-025: requisitos_menor reconoce el consentimiento del tutor vigente');
ROLLBACK;

-- Destinatarios de avisos (H-17.2, DEC-231, DEC-233): perfil_activo dice si un perfil está activo aunque
-- RLS no lo muestre a la sesión que publica el evento, sin devolver datos personales.
SELECT prueba.verifica(
  (SELECT bool_and(p.prosecdef) AND count(*) = 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'siglim' AND p.proname = 'perfil_activo'),
  'DEC-233: perfil_activo es SECURITY DEFINER');
SELECT prueba.verifica(
  has_function_privilege('siglim_app', 'siglim.perfil_activo(uuid)', 'EXECUTE')
  AND NOT has_function_privilege('siglim_publico', 'siglim.perfil_activo(uuid)', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'siglim.perfil_activo(uuid)', 'EXECUTE')
  AND NOT has_function_privilege('authenticated', 'siglim.perfil_activo(uuid)', 'EXECUTE'),
  'DEC-233: solo siglim_app ejecuta perfil_activo');

BEGIN;
UPDATE siglim.perfiles SET activo = false WHERE id = '30000000-0000-4000-8000-000000000009';   -- Tesorero
SET LOCAL ROLE siglim_app;
SELECT prueba.como('30000000-0000-4000-8000-000000000006');   -- Directiva B (ámbito CLUB)
SELECT prueba.verifica((SELECT count(*) FROM siglim.perfiles WHERE id = '30000000-0000-4000-8000-000000000003') = 0,
  'RNF-012: la directiva B no ve por RLS el perfil del Capturista');
SELECT prueba.verifica(siglim.perfil_activo('30000000-0000-4000-8000-000000000003') IS TRUE,
  'DEC-233: perfil_activo reconoce un perfil activo aunque RLS no lo muestre');
SELECT prueba.verifica(siglim.perfil_activo('30000000-0000-4000-8000-000000000009') IS FALSE,
  'DEC-233: perfil_activo distingue un perfil desactivado');
SELECT prueba.verifica(siglim.perfil_activo(gen_random_uuid()) IS NULL,
  'DEC-233: perfil_activo devuelve NULL si el perfil no existe');
ROLLBACK;

-- Folio de expedientes (H-27.1, RF-057): siguiente_consecutivo_expediente da el consecutivo de la liga
-- aunque RLS oculte los expedientes a la sesión que aprueba la cédula, sin devolver datos.
SELECT prueba.verifica(
  (SELECT bool_and(p.prosecdef) AND count(*) = 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'siglim' AND p.proname = 'siguiente_consecutivo_expediente'),
  'H-27.1: siguiente_consecutivo_expediente es SECURITY DEFINER');
SELECT prueba.verifica(
  has_function_privilege('siglim_app', 'siglim.siguiente_consecutivo_expediente(uuid, text)', 'EXECUTE')
  AND NOT has_function_privilege('siglim_publico', 'siglim.siguiente_consecutivo_expediente(uuid, text)', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'siglim.siguiente_consecutivo_expediente(uuid, text)', 'EXECUTE')
  AND NOT has_function_privilege('authenticated', 'siglim.siguiente_consecutivo_expediente(uuid, text)', 'EXECUTE'),
  'H-27.1: solo siglim_app ejecuta siguiente_consecutivo_expediente');

BEGIN;
INSERT INTO siglim.expedientes (liga_id, temporada_id, folio, origen) VALUES
  ('a0000000-0000-4000-8000-000000000001', '50000000-0000-4000-8000-000000000001', 'EXP-2026-0007', 'MANUAL'),
  ('a0000000-0000-4000-8000-000000000001', '50000000-0000-4000-8000-000000000001', 'EXP-2026-0012', 'MANUAL'),
  ('a0000000-0000-4000-8000-000000000001', '50000000-0000-4000-8000-000000000001', 'EXP-2026-B', 'MANUAL'),
  ('a0000000-0000-4000-8000-000000000001', '50000000-0000-4000-8000-000000000001', 'EXP-2025-0099', 'MANUAL');
SET LOCAL ROLE siglim_app;
SELECT prueba.como('30000000-0000-4000-8000-000000000006');   -- Directiva B (ámbito CLUB)
SELECT prueba.verifica((SELECT count(*) FROM siglim.expedientes) = 0,
  'RLS: la directiva B no ve los expedientes manuales de la liga');
SELECT prueba.verifica(
  siglim.siguiente_consecutivo_expediente('a0000000-0000-4000-8000-000000000001', 'EXP-2026-') = 13,
  'H-27.1: el consecutivo sigue al mayor folio numérico del prefijo aunque RLS no muestre los expedientes');
SELECT prueba.verifica(
  siglim.siguiente_consecutivo_expediente('a0000000-0000-4000-8000-000000000001', 'EXP-2027-') = 1,
  'H-27.1: un prefijo sin folios empieza en 1');
SELECT prueba.verifica(
  siglim.siguiente_consecutivo_expediente(gen_random_uuid(), 'EXP-2026-') = 1,
  'H-27.1: el consecutivo es por liga');
ROLLBACK;
-- Bandeja de salida de los avisos (B-32.1, DEC-263): encolar_correos_aviso escribe el correo de los avisos
-- de esta transacción aunque RLS oculte los perfiles a la sesión que publica el evento, sin devolver correos.
SELECT prueba.verifica(
  (SELECT bool_and(p.prosecdef) AND count(*) = 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'siglim' AND p.proname = 'encolar_correos_aviso'),
  'DEC-263: encolar_correos_aviso es SECURITY DEFINER');
SELECT prueba.verifica(
  has_function_privilege('siglim_app', 'siglim.encolar_correos_aviso(uuid[], varchar, text)', 'EXECUTE')
  AND NOT has_function_privilege('siglim_publico', 'siglim.encolar_correos_aviso(uuid[], varchar, text)', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'siglim.encolar_correos_aviso(uuid[], varchar, text)', 'EXECUTE')
  AND NOT has_function_privilege('authenticated', 'siglim.encolar_correos_aviso(uuid[], varchar, text)', 'EXECUTE'),
  'DEC-263: solo siglim_app ejecuta encolar_correos_aviso');

BEGIN;
UPDATE siglim.perfiles SET correo = 'capturista@prueba.test' WHERE id = '30000000-0000-4000-8000-000000000003';
UPDATE siglim.perfiles SET correo = NULL WHERE id = '30000000-0000-4000-8000-000000000009';   -- Tesorero sin correo
INSERT INTO siglim.notificaciones (id, perfil_id, evento, titulo, enlace) VALUES
  ('3a000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000003', 'CEDULA_DEVUELTA', 'Cédula devuelta', '/app/partidos/p/cedula'),
  ('3a000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000009', 'COBRO_VENCIDO', 'Cobro vencido', '/app/tesoreria');
INSERT INTO siglim.notificaciones (id, perfil_id, evento, titulo, enlace, creada_en) VALUES
  ('3a000000-0000-4000-8000-000000000003', '30000000-0000-4000-8000-000000000003', 'CEDULA_DEVUELTA', 'Cédula devuelta', '/app/partidos/p/cedula', now() - interval '1 day');
SET LOCAL ROLE siglim_app;
SELECT prueba.como('30000000-0000-4000-8000-000000000006');   -- Directiva B (ámbito CLUB)
SELECT prueba.verifica((SELECT count(*) FROM siglim.perfiles WHERE id = '30000000-0000-4000-8000-000000000003') = 0,
  'RNF-012: la directiva B no ve por RLS el perfil del Capturista');
SELECT prueba.verifica(
  siglim.encolar_correos_aviso(ARRAY['3a000000-0000-4000-8000-000000000001', '3a000000-0000-4000-8000-000000000002',
                                     '3a000000-0000-4000-8000-000000000003']::uuid[], 'SIGLIM · Cédula devuelta', 'Texto') = 1,
  'DEC-263: encola solo el aviso de esta transacción cuyo perfil tiene correo, aunque RLS no lo muestre');
SELECT prueba.verifica(
  siglim.encolar_correos_aviso(ARRAY['3a000000-0000-4000-8000-000000000001']::uuid[], 'SIGLIM · Cédula devuelta', 'Texto') = 0,
  'DEC-263: no encola dos veces el correo del mismo aviso');
RESET ROLE;
SELECT prueba.verifica(
  (SELECT destinatario = 'capturista@prueba.test' AND estado = 'PENDIENTE' AND intentos = 0
     FROM siglim.correos_salientes WHERE notificacion_id = '3a000000-0000-4000-8000-000000000001'),
  'RF-143: el correo queda PENDIENTE con el destinatario del perfil');
UPDATE siglim.perfiles SET activo = false WHERE id = '30000000-0000-4000-8000-000000000003';
INSERT INTO siglim.notificaciones (id, perfil_id, evento, titulo, enlace) VALUES
  ('3a000000-0000-4000-8000-000000000004', '30000000-0000-4000-8000-000000000003', 'CEDULA_DEVUELTA', 'Cédula devuelta', '/app');
SET LOCAL ROLE siglim_app;
SELECT prueba.verifica(
  siglim.encolar_correos_aviso(ARRAY['3a000000-0000-4000-8000-000000000004']::uuid[], 'SIGLIM · Cédula devuelta', 'Texto') = 0,
  'DEC-263: un perfil desactivado no recibe correo');
ROLLBACK;

\o

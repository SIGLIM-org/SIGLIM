#!/usr/bin/env bash
# Prueba la semilla de demostración (../seed.sql, T-05.1) en una base propia con el entorno de Supabase
# simulado: aplica todas las migraciones, comprueba la guarda de temporada activa, carga la semilla DOS
# veces (idempotencia) y verifica conteos, cuentas y tabla con prueba_semilla.sql.
#
# Uso:  PGHOST=localhost PGPORT=5432 PGUSER=postgres ./probar_semilla.sh   (ejecutar.sh también la llama)
# La base «siglim_semilla» se crea en cada ejecución y se borra al terminar.
set -euo pipefail
cd "$(dirname "$0")"
BD=siglim_semilla
SEMILLA=../seed.sql
SALIDA=$(mktemp)
# Al salir se borra la base: si quedara, ejecutar.sh no podría borrar los roles del clúster.
trap 'rm -f "$SALIDA"; PGOPTIONS="-c client_min_messages=warning" psql -q -d postgres -c "DROP DATABASE IF EXISTS $BD"' EXIT

PGOPTIONS='-c client_min_messages=warning' psql -q -d postgres -c "DROP DATABASE IF EXISTS $BD"
psql -q -d postgres -c "CREATE DATABASE $BD" >/dev/null

# Los roles son del clúster y ejecutar.sh puede haberlos creado ya: se crean solo los que falten y la
# simulación se aplica sin sus CREATE ROLE.
psql -q -d $BD -v ON_ERROR_STOP=1 -c "DO \$\$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN CREATE ROLE anon NOLOGIN; END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN CREATE ROLE authenticated NOLOGIN; END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'service_role') THEN CREATE ROLE service_role NOLOGIN BYPASSRLS; END IF;
END \$\$" >/dev/null
grep -v '^CREATE ROLE' mock_supabase.sql | psql -q -d $BD -v ON_ERROR_STOP=1 -f -
for migracion in ../migrations/*.sql; do
  psql -q -d $BD -v ON_ERROR_STOP=1 -f "$migracion" 2>&1 | { grep -v NOTICE || true; }
done

echo "== Semilla 1/4: la guarda se detiene si otra temporada está ACTIVA"
psql -q -d $BD -v ON_ERROR_STOP=1 >/dev/null <<'SQL'
INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio)
VALUES ('9a000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000001', 'Temporada de prueba (guarda)', '2026-01-10');
INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo)
VALUES ('9a000000-0000-4000-8000-000000000001', 1, 'Parámetros de la temporada de prueba');
UPDATE siglim.temporadas SET estado = 'ACTIVA' WHERE id = '9a000000-0000-4000-8000-000000000001';
-- Perfil preexistente con el correo de +directiva (mayúsculas distintas): la semilla debe reutilizarlo
INSERT INTO siglim.perfiles (id, nombre_mostrado, correo)
VALUES ('9b000000-0000-4000-8000-000000000001', 'Directiva existente', 'LopezMezaLeonardo553+Directiva@gmail.com');
SQL
if psql -q -d $BD -v ON_ERROR_STOP=1 -o /dev/null -f $SEMILLA >"$SALIDA" 2>&1; then
  echo "FALLA: la semilla cargó con otra temporada ACTIVA"; exit 1
fi
grep -o 'ERROR: .*' "$SALIDA"
psql -q -d $BD -v ON_ERROR_STOP=1 -tA -c "SELECT CASE WHEN count(*) = 0 THEN 'OK la guarda no dejó datos de la semilla'
  ELSE 'FALLA: quedaron ' || count(*) || ' clubes demo' END FROM siglim.clubes WHERE id::text LIKE '5eed%'"
psql -q -d $BD -v ON_ERROR_STOP=1 -c "UPDATE siglim.temporadas SET estado = 'CERRADA' WHERE id = '9a000000-0000-4000-8000-000000000001'" >/dev/null

echo "== Semilla 2/4: primera carga (solo avisos y errores)"
PGOPTIONS='-c client_min_messages=warning' psql -q -d $BD -v ON_ERROR_STOP=1 -o /dev/null -f $SEMILLA 2>&1 | sed 's/^psql:[^ ]* //'

echo "== Semilla 3/4: se invitan dos cuentas en Auth y se carga otra vez"
psql -q -d $BD -v ON_ERROR_STOP=1 >/dev/null <<'SQL'
INSERT INTO auth.users (id, email, created_at) VALUES
  ('9c000000-0000-4000-8000-000000000001', 'LopezMezaLeonardo553+Programador@gmail.com', now()),
  ('9c000000-0000-4000-8000-000000000002', 'lopezmezaleonardo553+directiva@gmail.com', now());
SQL
psql -q -d $BD -v ON_ERROR_STOP=1 -o /dev/null -f $SEMILLA 2>&1 | sed 's/^psql:[^ ]* NOTICE:  //'

echo "== Semilla 4/4: comprobaciones"
psql -q -d $BD -v ON_ERROR_STOP=1 -o /dev/null -f prueba_semilla.sql 2>&1 | sed 's/^psql:[^ ]* NOTICE:  //'
echo "Prueba de la semilla completada sin errores."

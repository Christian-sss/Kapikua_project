#!/bin/bash
# Deja al día una base de desarrollo YA creada (volumen pgdata existente) con lo que agregó el asistente (ADR-22).
# En un volumen nuevo no hace falta: los scripts de docker/postgres/init lo hacen solos.
#
# Es idempotente: se puede ejecutar varias veces; solo aplica lo que falta. No borra datos.
# Uso, desde la raíz del proyecto:   ./docker/actualizar-base-existente.sh
set -euo pipefail
cd "$(dirname "$0")/.."

pg() { docker compose exec -T postgres psql -v ON_ERROR_STOP=1 -q -tA "$@"; }

echo "1/4 Usuario y base del asistente"
if [ "$(pg -U postgres -c "select 1 from pg_roles where rolname='kapikua_asistente'")" != "1" ]; then
  pg -U postgres -c "CREATE USER kapikua_asistente WITH PASSWORD 'kapikua_asistente'"
fi
# La clave debe coincidir con la de docker-compose.yml y .run/*.xml
pg -U postgres -c "ALTER ROLE kapikua_asistente WITH PASSWORD 'kapikua_asistente'"
if [ "$(pg -U postgres -c "select 1 from pg_database where datname='kapikua_asistente'")" != "1" ]; then
  pg -U postgres -c "CREATE DATABASE kapikua_asistente OWNER kapikua_asistente"
fi

aplicar() { # contexto usuario archivo tabla_que_crea
  local existe
  existe=$(pg -U "$2" -d "kapikua_$1" -c "select 1 from information_schema.tables where table_schema='$1' and table_name='$4'")
  if [ "$existe" = "1" ]; then echo "   $3: ya aplicado"; return; fi
  pg -U "$2" -d "kapikua_$1" < "database/$1/$3"
  echo "   $3: aplicado"
}

echo "2/4 Esquema del asistente"
aplicar asistente kapikua_asistente V1__base.sql conversacion
aplicar asistente kapikua_asistente V2__acciones_y_borradores.sql borrador
aplicar asistente kapikua_asistente V3__uso_mensual_del_modelo.sql uso_modelo

echo "3/4 Consentimiento ASISTENTE_IA en identidad"
if pg -U kapikua_identidad -d kapikua_identidad -c "select pg_get_constraintdef(oid) from pg_constraint where conname='chk_consentimiento_tipo'" | grep -q ASISTENTE_IA; then
  echo "   V2__consentimiento_asistente.sql: ya aplicado"
else
  pg -U kapikua_identidad -d kapikua_identidad < database/identidad/V2__consentimiento_asistente.sql
  echo "   V2__consentimiento_asistente.sql: aplicado"
fi

echo "4/4 Comprobando conexión con la clave del compose"
PGPASSWORD=kapikua_asistente docker compose exec -T -e PGPASSWORD=kapikua_asistente postgres \
  sh -c 'psql -h $(hostname -i) -U kapikua_asistente -d kapikua_asistente -tAc "select '"'"'conecta'"'"'"'
echo "Listo. Reconstruye con: docker compose up -d --build"

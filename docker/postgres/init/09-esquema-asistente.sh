#!/bin/bash
# ADR-22: esquema de asistente-service en kapikua_asistente (copias de database/asistente/).
set -e
for f in V1__base.sql V2__acciones_y_borradores.sql V3__uso_mensual_del_modelo.sql; do
  psql -v ON_ERROR_STOP=1 --username kapikua_asistente --dbname kapikua_asistente \
    -f /docker-entrypoint-initdb.d/sql-asistente/$f
done

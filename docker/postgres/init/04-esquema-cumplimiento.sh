#!/bin/bash
# Fase 3: esquema y parámetros de cumplimiento-service en kapikua_cumplimiento (copia de database/cumplimiento/V1__base.sql).
set -e
psql -v ON_ERROR_STOP=1 --username kapikua_cumplimiento --dbname kapikua_cumplimiento \
  -f /docker-entrypoint-initdb.d/sql-cumplimiento/V1__base.sql

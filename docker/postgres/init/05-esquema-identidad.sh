#!/bin/bash
# Fase 4: esquema de identidad-service en kapikua_identidad (copia de database/identidad/V1__base.sql).
set -e
psql -v ON_ERROR_STOP=1 --username kapikua_identidad --dbname kapikua_identidad \
  -f /docker-entrypoint-initdb.d/sql-identidad/V1__base.sql

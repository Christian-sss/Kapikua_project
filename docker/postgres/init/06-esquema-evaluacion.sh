#!/bin/bash
# Fase 5: esquema de evaluacion-service en kapikua_evaluacion (copia de database/evaluacion/V1__base.sql).
set -e
psql -v ON_ERROR_STOP=1 --username kapikua_evaluacion --dbname kapikua_evaluacion \
  -f /docker-entrypoint-initdb.d/sql-evaluacion/V1__base.sql

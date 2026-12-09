#!/bin/bash
# Fase 4: esquema de identidad-service en kapikua_identidad (copias de database/identidad/V1__base.sql y V2).
set -e
for script in V1__base.sql V2__consentimiento_asistente.sql; do
  psql -v ON_ERROR_STOP=1 --username kapikua_identidad --dbname kapikua_identidad \
    -f /docker-entrypoint-initdb.d/sql-identidad/$script
done

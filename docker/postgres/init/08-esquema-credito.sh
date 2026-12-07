#!/bin/bash
# Fase 7: esquema de credito-service en kapikua_credito (copias de database/credito/V1__base.sql y V2).
set -e
for script in V1__base.sql V2__estados_desembolso.sql; do
  psql -v ON_ERROR_STOP=1 --username kapikua_credito --dbname kapikua_credito \
    -f /docker-entrypoint-initdb.d/sql-credito/$script
done

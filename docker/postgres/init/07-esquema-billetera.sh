#!/bin/bash
# Fase 6: esquema de billetera-service en kapikua_billetera (copias de database/billetera/V1__base.sql y V2).
set -e
for script in V1__base.sql V2__retencion_activa.sql; do
  psql -v ON_ERROR_STOP=1 --username kapikua_billetera --dbname kapikua_billetera \
    -f /docker-entrypoint-initdb.d/sql-billetera/$script
done

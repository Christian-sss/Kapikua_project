#!/bin/bash
# Idempotencia de los consumidores (fase 2): tabla evento_procesado en la base de cada servicio (credito-service
# consume CobroRecibido en kapikua_credito desde la fase 7). kapikua_monolito la conserva hasta retirarse en la fase 8.
set -e
for ctx in identidad billetera evaluacion credito cumplimiento monolito; do
  psql -v ON_ERROR_STOP=1 --username "kapikua_${ctx}" --dbname "kapikua_${ctx}" \
    -f /docker-entrypoint-initdb.d/sql-servicios/evento_procesado.sql
done

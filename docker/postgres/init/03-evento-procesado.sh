#!/bin/bash
# Idempotencia de los consumidores (fase 2): tabla evento_procesado en la base de cada servicio.
set -e
for ctx in identidad billetera evaluacion credito cumplimiento; do
  psql -v ON_ERROR_STOP=1 --username "kapikua_${ctx}" --dbname "kapikua_${ctx}" \
    -f /docker-entrypoint-initdb.d/sql-servicios/evento_procesado.sql
done

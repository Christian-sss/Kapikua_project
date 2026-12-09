# Cómo ejecutar Kapikua (desarrollo)

## Con Docker (recomendado)

```bash
docker compose up -d --build
```

Se entra por el gateway: <http://localhost:8080>. Postgres queda publicado en el puerto **5433** del equipo y RabbitMQ en el 5672 (consola en el 15672).

### Si el volumen de Postgres ya existía

Los scripts de `docker/postgres/init` solo corren con un volumen nuevo. Para dejar al día una base existente (usuario y base del asistente, esquema V1–V3 e identidad V2) ejecuta, desde la raíz:

```bash
./docker/actualizar-base-existente.sh
docker compose up -d --build
```

El script es idempotente: solo aplica lo que falta y no borra datos. Alternativa que borra todo: `docker compose down -v`.

### Datos de demostración (usuarios para entrar)

Una base nueva arranca **vacía**: no hay administrador ni clientes. Con los contenedores levantados, ejecuta una sola vez:

```bash
./docker/cargar-datos-demo.sh
```

Pide por pantalla la clave del Administrador y de todos los clientes de demostración (no se guarda en ningún archivo) y carga 1 administrador, 31 clientes con billetera y movimientos, historiales, alertas y reclamos. Se entra con `admin@kapikua.pe` o con cualquier correo de `database/demo/CLIENTES.txt` (por ejemplo `lucia.condori@gmail.com`, con aval y saldo para probar un préstamo). Si la base ya tiene usuarios, el script no hace nada.

## Desplegar en una VM de Azure (demostración)

Para una demo basta una sola máquina virtual con Docker; no se necesita nada más de Azure.

1. Crea una VM Linux (Ubuntu) con **8 GB de RAM o más** (por ejemplo `Standard_B4ms` o `Standard_D2s_v5`): los siete servicios, Postgres y RabbitMQ juntos no caben en menos.
2. En la VM instala Docker (con el plugin `docker compose`) y clona el repositorio.
3. En la raíz del proyecto:
   ```bash
   docker compose up -d --build
   ./docker/cargar-datos-demo.sh
   ```
4. En las reglas de red de la VM (grupo de seguridad) abre **solo el puerto 8080**. **No abras 5433 (Postgres), 5672 ni 15672 (RabbitMQ)**: el compose los publica y usan claves de desarrollo.
5. Entra por `http://IP-DE-LA-VM:8080`.

Notas:
- Con `http://` deja `KAPIKUA_COOKIE_SEGURA` en `false`; solo pásala a `true` si pones HTTPS delante.
- Los secretos (`KAPIKUA_JWT_SECRETO`, `KAPIKUA_TOKEN_INTERNO`, `KAPIKUA_TOKEN_ASISTENTE`, `KAPIKUA_TOKEN_BORRADORES`) traen valores de desarrollo; para algo más que una demo, expórtalos con valores propios antes de `docker compose up`.
- El asistente arranca con el modelo simulado. Para usar IA real (Gemini): copia `.env.ejemplo` como `.env` **en la VM**, escribe la clave en `KAPIKUA_IA_API_KEY=` y ejecuta `docker compose up -d --build`. La clave se la pasa el equipo por un canal privado; `.env` está en `.gitignore` y **nunca debe subirse a GitHub** (el repositorio es público).
- Usa `docker compose start` / `stop` para encender y apagar; `docker compose up -d` vuelve a crear los contenedores y el asistente volvería al modelo simulado si no están exportadas las variables.
- Si en Docker Desktop (Mac) `docker compose up` se queda en «Starting», reinicia Docker Desktop y usa `docker compose start`.

## Desde IntelliJ

**No ejecutes IntelliJ y Docker a la vez para los mismos servicios**: chocan en los puertos y duplican las conexiones a Postgres (el límite es 100 y se agota). O todo en Docker, o los servicios de IntelliJ con solo `postgres` y `rabbitmq` en Docker.

Cada servicio tiene su configuración en `.run/` con las variables de desarrollo ya puestas (tokens, secreto JWT y base de datos en `127.0.0.1:5433`). Antes de ejecutar un servicio, detén su contenedor para no chocar el puerto:

```bash
docker compose stop credito-service
```

Los servicios fallan al arrancar si falta `KAPIKUA_TOKEN_INTERNO` (las rutas `/internal/**` nunca quedan abiertas por olvido). El asistente no recibe ese token: solo el de solo lectura (`KAPIKUA_TOKEN_ASISTENTE`) y el de borradores (`KAPIKUA_TOKEN_BORRADORES`). La clase `KapikuaApiApplication` ya no existe; si IntelliJ conserva una configuración con ese nombre, bórrala.

## Asistente (ADR-22)

| Variable | Para qué | Por defecto |
|---|---|---|
| `KAPIKUA_IA_PROVEEDOR` | `simulado` (sin red), `ollama` u `openai` (formato de chat de OpenAI: Gemini, Groq, OpenAI, Mistral...) | `simulado` |
| `KAPIKUA_IA_URL` | Ollama: `http://host.docker.internal:11434` o `https://ollama.com`. OpenAI: la base antes de `/chat/completions` | local |
| `KAPIKUA_IA_MODELO` | Modelo a usar | `llama3.1` |
| `KAPIKUA_IA_API_KEY` | Clave o token del proveedor (obligatoria con `openai`). **Solo por entorno**: nunca en un archivo ni en el repositorio | vacía |
| `KAPIKUA_IA_LLAMADAS_MENSUALES` | Tope mensual de llamadas al proveedor (control de costos) | 20000 |

Ejemplo con Ollama en la nube, sin dejar la clave en el historial:

```bash
read -s KAPIKUA_IA_API_KEY && export KAPIKUA_IA_API_KEY
export KAPIKUA_IA_PROVEEDOR=ollama KAPIKUA_IA_URL=https://ollama.com KAPIKUA_IA_MODELO=<modelo>
docker compose up -d --build
```

Ejemplo con **Gemini** (clave gratuita en <https://aistudio.google.com/apikey>; `openai` es el formato de la API, no la empresa):

```bash
read -s KAPIKUA_IA_API_KEY && export KAPIKUA_IA_API_KEY
export KAPIKUA_IA_PROVEEDOR=openai KAPIKUA_IA_URL=https://generativelanguage.googleapis.com/v1beta/openai KAPIKUA_IA_MODELO=gemini-flash-lite-latest
docker compose up -d --build asistente-service
```

Los nombres de modelo cambian con el tiempo y algunos de la lista dan 404: prueba el tuyo con `curl` contra `<URL>/chat/completions` antes de arrancar (debe responder 200). Con **Groq**: `KAPIKUA_IA_URL=https://api.groq.com/openai/v1` y el modelo que muestre su consola.

- Si el proveedor falla o se agota el tope mensual, el cliente recibe un aviso y sigue desde las pantallas de Kapikua. Tras 5 fallas seguidas el circuito deja de llamar al proveedor 30 s.
- Las métricas (solo números) salen en el registro cada 10 minutos: `docker compose logs asistente-service | grep asistente.metricas`.
- Motivo de una falla del modelo: `docker compose logs asistente-service | grep asistente.ia`.
- Las frases de referencia para medir el acierto de la IA están en `asistente-service/src/test/resources/frases-de-referencia.csv`.

## Pruebas

```bash
RABBITMQ_PORT=5999 KAPIKUA_DB_PRUEBAS=jdbc:postgresql://localhost:5432/<base_temporal> KAPIKUA_DB_USUARIO=$(whoami) ./mvnw -o verify
```

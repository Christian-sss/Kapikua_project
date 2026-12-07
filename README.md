# Kapikua API

Billetera digital con microcréditos para pequeños negocios. Spring Boot 4.1, Java 21, Maven multimódulo, PostgreSQL 16
y RabbitMQ. Desde la rama `migracion-microservicios` el sistema son cinco servicios, un gateway y una librería común;
el monolito ya no existe.

## Módulos y puertos

| Módulo | Puerto | Base de datos | Qué hace |
|---|---|---|---|
| `gateway` | **8080** (único puerto expuesto) | — | Spring Cloud Gateway: enruta por ruta y bloquea `/internal/**` |
| `identidad-service` | 8081 | `kapikua_identidad` | Registro, inicio de sesión con captcha, JWT en cookie, OTP, consentimientos. Sirve la portada y los archivos estáticos (`/css`, `/js`) |
| `billetera-service` | 8082 | `kapikua_billetera` | Billetera, transferencias, pagos a negocios, recargas y retiros, simuladores del banco y de la red de recaudación, retención activa |
| `evaluacion-service` | 8083 | `kapikua_evaluacion` | Evaluación crediticia, nivel e historial |
| `credito-service` | 8084 | `kapikua_credito` | Simulación, solicitud, oferta, aval, préstamo, pagos, cobranza programada, Financiera simulada y **saga del desembolso** |
| `cumplimiento-service` | 8085 | `kapikua_cumplimiento` | Alertas, reclamos, parámetros regulatorios y reportes (con descarga en Excel) |
| `kapikua-common` | — | — | Librería compartida: `Dinero`, `Result`, cliente REST interno, mensajería, JWT |
| PostgreSQL | 5433 (host) → 5432 | una base por servicio | Usuario/clave de cada base: `kapikua_<servicio>` (solo desarrollo) |
| RabbitMQ | 5672, consola en 15672 | — | Exchange `kapikua.eventos` y una cola durable por servicio |

Reglas de la arquitectura (las comprueba ArchUnit en cada servicio):

- Un servicio solo importa de `kapikua-common`; con los demás habla por REST interno (`/internal/**`, cabecera
  `X-Internal-Token`) o por eventos de RabbitMQ.
- Ningún servicio lee la base de datos de otro.
- Toda llamada que mueve dinero lleva una `referencia` única e idempotente (por ejemplo `DES-{codigoCredito}` en el
  desembolso o `CUO-{cuotaId}-{fecha}` en el cobro de una cuota).
- Billetera y evaluación son hexagonales (su dominio no depende de Spring); identidad, créditos y cumplimiento son por
  capas.

### Rutas del gateway

| Ruta | Servicio |
|---|---|
| `/`, `/inicio`, `/login`, `/registro`, `/logout`, `/admin` (exacto), `/css/**`, `/js/**` | identidad |
| `/nivel`, `/evaluacion/**` | evaluación |
| `/billetera/**`, `/simulador/**`, `/notificaciones/**` | billetera |
| `/credito/**` | crédito |
| `/admin/**`, `/reclamos/**` | cumplimiento |
| cualquier otra | redirige a `/inicio` |

## Cómo levantar todo

Requisitos: Docker con Compose v2.

```bash
docker compose up --build
```

Abre <http://localhost:8080>. La primera vez Postgres crea las bases y los esquemas desde `docker/postgres/init/`
(solo se ejecutan con el volumen vacío). Para empezar de cero:

```bash
docker compose down -v && docker compose up --build
```

Variables opcionales (tienen valores de desarrollo): `KAPIKUA_JWT_SECRETO` y `KAPIKUA_TOKEN_INTERNO`. En producción hay
que cambiarlas y poner `KAPIKUA_COOKIE_SEGURA=true`.

### Compilar y probar sin Docker

```bash
./mvnw verify
```

Compila los siete módulos, corre las pruebas unitarias y de arquitectura y exige la cobertura mínima del dominio
(70 % de líneas y ramas). Las pruebas de integración con base de datos se saltan solas; para correrlas, crea una base
temporal con los scripts de `database/<servicio>/` y exporta:

```bash
export KAPIKUA_DB_PRUEBAS=jdbc:postgresql://localhost:5432/<base-temporal>
export KAPIKUA_DB_USUARIO=<usuario>
export RABBITMQ_PORT=5999   # un puerto sin nada: evita publicar en tu RabbitMQ real
./mvnw verify
```

El CI (`.github/workflows/ci.yml`) corre `mvn -B verify` en cada push y pull request.

## Usuarios de prueba

La base no trae usuarios sembrados. Se crean así:

**Clientes.** Regístralos en <http://localhost:8080/registro> (DNI de 8 dígitos, fecha de nacimiento, nombres,
apellidos, correo `@gmail.com`, `@outlook.com`, `@kapikua.com`, `@upt.pe` o `@virtual.upt.pe`, celular de 9 dígitos que
empiece con 9 sin secuencias como `987654321`, y una contraseña que cumpla la política). Al registrarse se abre su
billetera ACTIVA con S/ 0,00 y nivel 0. El inicio de sesión pide el captcha de la imagen. Los códigos OTP y los de
aceptación del préstamo se muestran en pantalla (en producción llegarían por SMS).

Para tener saldo: en `/billetera` genera una recarga y confírmala en el simulador del banco
(`/simulador/banco`) o de la red de recaudación (`/simulador/red-recaudacion`).

**Administrador.** No se registra por la pantalla: se promueve a un cliente ya registrado.

```bash
docker compose exec postgres psql -U postgres -d kapikua_identidad \
  -c "UPDATE identidad.usuario SET rol = 'ADMINISTRADOR' WHERE dni = '<DNI del cliente>'"
```

Al volver a iniciar sesión entra al panel `/admin` (alertas, reclamos, reportes y Excel).

**Cliente con historial para pedir crédito.** Un cliente nuevo está en nivel 0 y solo recibe ofertas pequeñas. Para
pedir montos de nivel 1 hacen falta cobros semanales en su billetera; en las pruebas de integración eso lo siembra
`DatosDePrueba.conHistoriaDeCobros`.

## Saga del desembolso (CU-10)

Aceptar una oferta crea el préstamo en `PENDIENTE_DESEMBOLSO` y pide el abono a billetera con la referencia
`DES-{codigoCredito}`. Si billetera responde, el préstamo pasa a `VIGENTE` con su cronograma. Si no responde, sigue
pendiente y una tarea reintenta cada minuto con la **misma referencia**, así el abono ocurre una sola vez. Si billetera
lo rechaza, el préstamo pasa a `ANULADO`, se libera al aval y se avisa la anulación a la Financiera simulada.

Prueba de falla: `docker compose stop billetera-service`, aceptar una oferta (queda `PENDIENTE_DESEMBOLSO`),
`docker compose start billetera-service` y esperar un minuto.

## Estructura

```
kapikua-common/        librería compartida
identidad-service/     billetera-service/    evaluacion-service/
credito-service/       cumplimiento-service/ gateway/
database/<servicio>/   scripts SQL de cada base (V1, V2...)
docker/postgres/init/  bases, usuarios y esquemas que crea Postgres al arrancar
diagrams/              diagramas del proyecto
```

# `InternalAuthFilter` / `InternalAuthConfig`

Paquete: `com.ingsis.assets.auth`

## Qué es

Autenticación entre servicios por secreto compartido. Assets es interno: solo
snippet-service lo llama, y lo hace con el header `X-Internal-Token`.

## Responsabilidad

- `InternalAuthFilter` (servlet filter, `/*`): compara el header con
  `INTERNAL_API_TOKEN` en tiempo constante (`MessageDigest.isEqual` sobre bytes
  UTF-8). Si falta o no coincide, responde `401` con un `ProblemDetail`
  (`title: "Unauthorized"`), igual que el resto de errores de la API: lanza
  `InternalAuthenticationException` y delega en el `HandlerExceptionResolver` de
  MVC, que la resuelve en `ApiExceptionHandler`.
- Exentos: solo `/actuator/health` y `/actuator/health/**` (healthchecks). La
  exención se evalúa sobre la URI cruda y solo acepta segmentos alfanuméricos,
  así que rutas como `/actuator/health/../v1/...` o con `;`/`%2e` no califican.
- `InternalAuthConfig`: si `internal-auth.enabled` (default `true`) y el token
  está vacío, el contexto falla y la app no arranca. Con
  `INTERNAL_AUTH_ENABLED=false` deja el filtro sin registrar y loguea un WARN.
  `INTERNAL_AUTH_ENABLED` solo admite `true`/`false`: cualquier otro valor
  (`yes`, `0`, vacío, un typo) hace fallar el arranque, para que un valor ambiguo
  no apague la autenticación en silencio. Un token de menos de 32 caracteres
  arranca con un WARN.

## Detalles

- El token nunca se loguea (`InternalAuthProperties.toString()` lo oculta); el
  WARN de un rechazo solo dice método, ruta y si el header faltaba o era inválido.

## Depende de

- Propiedades `internal-auth.enabled` (`INTERNAL_AUTH_ENABLED`) e
  `internal-auth.token` (`INTERNAL_API_TOKEN`).

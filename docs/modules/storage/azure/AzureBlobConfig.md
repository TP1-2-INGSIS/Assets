# `AzureBlobConfig`

Paquete: `com.ingsis.assets.storage.azure`

## Qué es

Clase de configuración de Spring (`@Configuration`) que construye el cliente del
SDK de Azure y lo expone como bean.

## Responsabilidad

Crear un `BlobServiceClient` a partir de la connection string, con timeouts y
reintentos explícitos tomados de `AzureBlobProperties` (`azure.storage.client.*`):

- `HttpClientOptions` (cliente Netty): `connect-timeout` para abrir la conexión y
  `response-timeout` como timeout de respuesta, lectura y escritura por intento.
- `RequestRetryOptions`: exponencial, `max-tries` intentos, `retry-delay` /
  `max-retry-delay` entre ellos y `response-timeout` (redondeado a segundos, el
  SDK exige >= 1 s) como timeout por intento.

`AzureBlobStorage` además pasa `operation-timeout` a cada llamada: es el tope total
de la llamada, reintentos incluidos. Valores y variables de entorno en el README.

Sin esta configuración rigen los defaults del SDK: sin timeout por intento,
60 s de respuesta y 4 intentos con esperas de hasta 120 s; una llamada podía
colgar un pedido de snippet-service durante minutos.

## Por qué está separada de `AzureBlobStorage`

- Aísla el **cómo se construye** el cliente (credenciales/endpoint) del **cómo se
  usa** (las operaciones de blob). Junto con `AzureBlobStorage`, es el único lugar
  que depende del SDK de Azure.
- La connection string se resuelve desde `azure.storage.connection-string`, que
  en local apunta a Azurite y en producción se inyecta por variable de entorno o
  secret manager.

## Activación por perfil

Anotada `@Profile("!test")`: no se carga en tests, donde no hay un backend Azure
real al que conectarse.

## Depende de

- `com.azure.storage.blob.BlobServiceClient` / `BlobServiceClientBuilder`
- Propiedades `azure.storage.connection-string` y `azure.storage.client.*`

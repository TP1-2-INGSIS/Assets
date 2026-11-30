# `AzureBlobStorage`

Paquete: `com.ingsis.assets.storage.azure`

## Qué es

El **adaptador** que implementa la interfaz `storage.BlobStorage` usando el SDK
de Azure Blob Storage. Es el único punto del código de producción que importa
clases `com.azure.*`.

## Responsabilidad

Traducir las operaciones genéricas del puerto a **una sola llamada** del SDK cada
una, acotada por `azure.storage.client.operation-timeout` (reintentos incluidos):

- `put`: `uploadWithResponse` con el contenido y, si hay `contentType`, el header
  `x-ms-blob-content-type` en el mismo pedido (sobrescribe si existe).
- `get`: `downloadContentWithResponse` trae bytes y `contentType` juntos; un `404`
  (`BlobNotFound` o `ContainerNotFound`) es `Optional.empty()`.
- `delete`: `deleteIfExistsWithResponse`, devolviendo si el blob existía.

## Detalles

- El container no se verifica en cada operación (antes eran hasta 4 llamadas por
  pedido: `exists` del container, `exists` del blob, descarga y propiedades). Solo
  si una subida falla con `ContainerNotFound` se crea (`createIfNotExists`) y se
  reintenta la subida una vez. Esto evita el paso manual
  `az storage container create` de la guía de Azurite.
- Cualquier otro error del SDK (incluidos los timeouts) se propaga y el pedido
  termina en `5xx`, que snippet-service trata como falla del servicio.
- Funciona igual contra Azurite (local) y Azure real: solo cambia la connection
  string, que recibe a través del `BlobServiceClient` inyectado.

## Activación por perfil

Anotado `@Profile("!test")`: se registra en todos los perfiles **excepto** en
tests, donde se usa una implementación in-memory. Así el build no necesita
Azurite.

## Depende de

- `com.azure.storage.blob.BlobServiceClient` y `AzureBlobProperties` (provistos por `AzureBlobConfig`)
- Implementa: `storage.BlobStorage`

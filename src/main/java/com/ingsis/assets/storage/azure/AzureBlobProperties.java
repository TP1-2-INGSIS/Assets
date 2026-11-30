package com.ingsis.assets.storage.azure;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Timeouts y reintentos del cliente de Azure Blob ({@code azure.storage.client.*}). Los valores por
 * defecto (y sus variables de entorno) están en {@code application.properties}.
 *
 * @param connectTimeout máximo para abrir la conexión TCP
 * @param responseTimeout por intento: espera de la respuesta y de cada lectura/escritura del
 *     cuerpo; también es el {@code tryTimeout} de la política de reintentos
 * @param maxTries intentos totales por llamada (1 = sin reintentos)
 * @param retryDelay espera antes del primer reintento (crece exponencialmente)
 * @param maxRetryDelay tope de la espera entre reintentos
 * @param operationTimeout tope total de cada llamada al SDK, reintentos incluidos: lo máximo que un
 *     pedido de snippet-service espera por Azure
 */
@ConfigurationProperties("azure.storage.client")
public record AzureBlobProperties(
    Duration connectTimeout,
    Duration responseTimeout,
    int maxTries,
    Duration retryDelay,
    Duration maxRetryDelay,
    Duration operationTimeout) {}

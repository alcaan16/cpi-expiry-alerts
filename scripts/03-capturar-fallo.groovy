/**
 * Paso 3 de 3 — Capturar fallo (Exception Subprocess)
 *
 * Vive en un carril separado del flujo principal. Cloud Integration salta
 * aqui automaticamente si cualquier paso anterior lanza una excepcion sin
 * capturar — tipicamente, que la aplicacion externa no responda o
 * devuelva un error.
 *
 * CamelExceptionCaught es la propiedad estandar donde Cloud Integration
 * guarda el error que disparo el salto a esta rama, sea cual sea su
 * origen (una llamada HTTP fallida, un script, o cualquier otro paso).
 *
 * Verificado con un fallo real durante el desarrollo: al detener la
 * aplicacion externa a proposito, la llamada del paso anterior devolvio
 * un error HTTP y la ejecucion salto aqui. El mensaje termino con estado
 * Completed en el monitor (no Failed), confirmando que el fallo quedo
 * controlado en vez de silencioso.
 */

import com.sap.gateway.ip.core.customdev.util.Message
import groovy.json.JsonOutput

Message processData(Message message) {
    def exception = message.getProperty("CamelExceptionCaught")
    def errorMsg = exception ? exception.getMessage() : "Error sin detalle disponible"

    println "[P3 - Alertas de caducidad] Fallo en el envio al receptor: ${errorMsg}"

    // JsonOutput escapa comillas y saltos de linea del mensaje de error
    message.setBody(JsonOutput.toJson([error: "No se pudo entregar la alerta de caducidad", detalle: errorMsg]))
    message.setHeader("Content-Type", "application/json")

    return message
}

/**
 * Paso 1 de 3 — Filtrar borradores
 *
 * El origen de datos (una recepcion de mercancia via RAP/OData V4 sobre
 * BTP ABAP Environment) puede incluir entidades en estado borrador
 * (IsActiveEntity: false) junto a las activas. Un borrador tiene los
 * campos de negocio vacios y no debe llegar al resto del flujo.
 *
 * Entrada: el payload OData completo, con Receipt > Item > Batch anidado.
 * Salida: el mismo payload, con solo los Receipt activos.
 */

import com.sap.gateway.ip.core.customdev.util.Message
import groovy.json.JsonSlurper
import groovy.json.JsonOutput

Message processData(Message message) {
    def reader = message.getBody(java.io.Reader)
    def json = new JsonSlurper().parse(reader)

    json.value = json.value.findAll { it.IsActiveEntity == true }

    message.setBody(JsonOutput.toJson(json))
    return message
}

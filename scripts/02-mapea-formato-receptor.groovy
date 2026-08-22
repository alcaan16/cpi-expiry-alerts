/**
 * Paso 2 de 3 — Mapea a formato receptor
 *
 * La API de origen expone una jerarquia de tres niveles: un Receipt
 * (cabecera de recepcion) contiene varios Item (posiciones), y cada
 * Item contiene su Batch (lote, con fecha de caducidad y doble unidad).
 * La aplicacion externa no necesita esa jerarquia: necesita una fila
 * por lote, con los datos de cabecera ya incluidos en cada fila.
 *
 * Este paso recorre Receipt -> Item -> Batch y produce un array plano,
 * traduciendo los nombres de campo reales de la API a un contrato propio
 * (ver receiver/README.md para la tabla de correspondencias completa).
 *
 * Entrada: Receipt[] con _Item[] y _Batch[] anidados, ya sin borradores.
 * Salida: { "batches": [...] }, un objeto por lote.
 */

import com.sap.gateway.ip.core.customdev.util.Message
import groovy.json.JsonSlurper
import groovy.json.JsonOutput

Message processData(Message message) {
    def reader = message.getBody(java.io.Reader)
    def json = new JsonSlurper().parse(reader)

    def batches = []

    json.value.each { receipt ->
        receipt._Item.each { item ->
            item._Batch.each { batch ->
                batches << [
                    batchId       : batch.BatchNumber,
                    supplierBatch : batch.SupplierBatch,
                    materialId    : item.MaterialId,
                    materialName  : item.MaterialName,
                    expiryDate    : batch.ExpiryDate,
                    quantity      : batch.QtyUnits,
                    unit          : batch.BaseUnit,
                    weightQuantity: batch.QtyWeight,
                    weightUnit    : batch.WeightUnit,
                    plantId       : receipt.PlantId,
                    receiptNumber : receipt.ReceiptNumber,
                    supplierName  : receipt.SupplierName
                ]
            }
        }
    }

    message.setBody(JsonOutput.toJson([batches: batches]))
    message.setHeader("Content-Type", "application/json")
    return message
}

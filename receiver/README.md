# P3 — Receptor de alertas de caducidad

Aplicación externa de destino del iFlow de Integration Suite (P3). No es un
WMS ni un ERP: es un receptor mínimo que representa el tipo de sistema real
al que tendría sentido enviar datos de lote y caducidad — algo que actúa
sobre el vencimiento, no que simplemente los almacena.

## Por qué existe

P1 gestiona la recepción de mercancía con lote y doble unidad. P2 traza el
consumo de esos lotes con lógica FEFO. P3 integra: conecta P1 con un sistema
externo mediante un iFlow. Este receptor es ese sistema externo — deliberadamente
simple, para que el peso del proyecto quede en el iFlow, no aquí.

## Contrato de entrada

```
POST /api/receipts
Content-Type: application/json

{
  "batches": [
    {
      "batchId": "202608050001",
      "materialId": "MAT001",
      "materialName": "Pollo entero fresco",
      "expiryDate": "2026-08-12",
      "quantity": 500,
      "unit": "ST",
      "weightQuantity": 748.2,
      "weightUnit": "KG",
      "plantId": "1000",
      "receiptNumber": "0000000001",
      "supplierName": "Avicola del Sur, S.L."
    }
  ]
}
```

Un objeto por lote, ya aplanado desde la jerarquía real Receipt → Item → Batch
de la API de P1 por el Message Mapping del iFlow. Origen de cada campo:

| Campo del receptor | Origen real (API de P1) |
|---|---|
| `batchId` | `Batch.BatchNumber` |
| `materialId` / `materialName` | `Item.MaterialId` / `Item.MaterialName` |
| `expiryDate` | `Batch.ExpiryDate` |
| `quantity` / `unit` | `Batch.QtyUnits` / `Batch.BaseUnit` |
| `weightQuantity` / `weightUnit` | `Batch.QtyWeight` / `Batch.WeightUnit` |
| `plantId`, `receiptNumber`, `supplierName` | del `Receipt` padre, no de `Item`/`Batch` |

Por cada lote calcula `daysUntilExpiry` y lo clasifica en `status`:
- `caducado` — días negativos, la fecha ya pasó
- `proximo_a_caducar` — entre 0 y 7 días (umbral configurable, `ALERT_THRESHOLD_DAYS`)
- `ok` — más de 7 días
- `sin_fecha` — no llegó `expiryDate`

`alert` es `true` para `caducado` y `proximo_a_caducar`. Devuelve `400` si
`batches` no es un array.

## Otros endpoints

- `GET /api/alerts` — solo los lotes actualmente en alerta (caducados o próximos)
- `GET /api/history` — todo lo recibido desde que arrancó el proceso (en memoria, se pierde al reiniciar — suficiente para una demo local)

## Cómo levantarlo

```bash
npm install
npm start
```

Escucha en `http://localhost:3000` por defecto (`PORT` para cambiarlo).

## Exponerlo a Integration Suite

Integration Suite corre en la nube de SAP, así que no puede llamar directamente
a `localhost`. Con el receptor arrancado, en otra terminal:

```bash
ngrok http 3000
```

La URL pública que da `ngrok` es la que va en el HTTPS Receiver del iFlow.
Esto sí permite una llamada de salida en vivo y de verdad — a diferencia del
origen de datos (que usa un payload de muestra por las restricciones de acceso
del tenant de curso), aquí no hay ningún bloqueo de permisos: el receptor y
el túnel son enteramente tuyos.

## Prueba rápida sin el iFlow

```bash
curl -X POST http://localhost:3000/api/receipts \
  -H "Content-Type: application/json" \
  -d '{"batches":[{"batchId":"202608050001","materialId":"MAT001","materialName":"Pollo entero fresco","expiryDate":"2026-08-12","quantity":500,"unit":"ST","weightQuantity":748.2,"weightUnit":"KG","plantId":"1000","receiptNumber":"0000000001","supplierName":"Avicola del Sur, S.L."}]}'
```

## Límite conocido, documentado a propósito

En la API real de P1, `Batch.ReceiptUuid` viene a ceros
(`00000000-0000-0000-0000-000000000000`) en las entidades activas — solo se
rellena correctamente en los borradores. No afecta a este flujo porque el
`$expand` de origen ya entrega la jerarquía completa sin depender de ese
campo, pero queda anotado como comportamiento observado de la API, no como
algo asumido.

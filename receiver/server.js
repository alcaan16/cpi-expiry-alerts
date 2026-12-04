/**
 * P3 - Receptor de alertas de caducidad
 *
 * Aplicacion externa de destino del iFlow de Integration Suite. Recibe
 * un registro por lote (ya aplanado desde Receipt > Item > Batch por el
 * script Groovy 02 del iFlow), calcula los dias que quedan hasta la
 * caducidad y clasifica cada lote en caducado / proximo a caducar / ok.
 *
 * Contrato de entrada (nombres tomados de la API real de P1 tras el
 * aplanamiento; ver README para el mapeo completo Batch/Item -> aqui):
 *   POST /api/receipts
 *   { "batches": [ { batchId, materialId, materialName, expiryDate,
 *                     quantity, unit, weightQuantity, weightUnit,
 *                     plantId, receiptNumber, supplierName } ] }
 */

const express = require('express');
const app = express();

app.use(express.json());

const PORT = process.env.PORT || 3000;
const ALERT_THRESHOLD_DAYS = 7;

// Almacen en memoria: suficiente para un receptor de demo local.
// Se pierde al reiniciar el proceso - a proposito, no hace falta mas para esto.
let history = [];

function daysUntilExpiry(expiryDateStr) {
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const expiry = new Date(expiryDateStr);
  const diffMs = expiry - today;
  return Math.round(diffMs / (1000 * 60 * 60 * 24));
}

function classify(daysLeft) {
  if (daysLeft === null) return 'sin_fecha';
  if (daysLeft < 0) return 'caducado';
  if (daysLeft <= ALERT_THRESHOLD_DAYS) return 'proximo_a_caducar';
  return 'ok';
}

app.post('/api/receipts', (req, res) => {
  const batches = req.body?.batches;

  if (!Array.isArray(batches)) {
    return res.status(400).json({
      error: 'Se esperaba un cuerpo JSON con la forma { "batches": [...] }. Comprueba que la petición lleva la cabecera Content-Type: application/json.'
    });
  }

  const processed = batches.map((b) => {
    const daysLeft = b.expiryDate ? daysUntilExpiry(b.expiryDate) : null;
    const status = classify(daysLeft);
    return {
      ...b,
      daysUntilExpiry: daysLeft,
      status,
      alert: status === 'caducado' || status === 'proximo_a_caducar',
      receivedAt: new Date().toISOString()
    };
  });

  history.push(...processed);

  const alerts = processed.filter((r) => r.alert);
  const expired = processed.filter((r) => r.status === 'caducado');
  const expiringSoon = processed.filter((r) => r.status === 'proximo_a_caducar');

  console.log(`[${new Date().toISOString()}] ${processed.length} lote(s) recibidos: ${expired.length} caducado(s), ${expiringSoon.length} próximo(s) a caducar`);
  alerts.forEach((a) => {
    const etiqueta = a.status === 'caducado' ? 'CADUCADO' : 'próximo a caducar';
    console.log(`  -> [${etiqueta}] Lote ${a.batchId || '(sin id)'} · ${a.materialName || a.materialId || 'material sin id'} · ${a.daysUntilExpiry} día(s)`);
  });

  res.status(200).json({
    received: processed.length,
    alerts: alerts.length,
    expired: expired.length,
    expiringSoon: expiringSoon.length,
    details: processed
  });
});

// Solo lo que sigue en alerta ahora mismo
app.get('/api/alerts', (req, res) => {
  res.json(history.filter((r) => r.alert));
});

// Todo lo recibido desde que arrancó el proceso, para inspección
app.get('/api/history', (req, res) => {
  res.json(history);
});

app.listen(PORT, () => {
  console.log(`Receptor de alertas de caducidad escuchando en puerto ${PORT}`);
  console.log(`POST http://localhost:${PORT}/api/receipts`);
});

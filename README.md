#### Parte de un portfolio de tres proyectos sobre el mismo hilo funcional: recepción → lote → FEFO → alerta de caducidad. Ver el conjunto en [alcaan16.es](https://alcaan16.es/)
---

# cpi-expiry-alerts

Integración entre una recepción de mercancía con lote (SAP BTP ABAP Environment / RAP)
y una aplicación externa de alertas de vida útil, construida con SAP Integration Suite
(Cloud Integration). Tercer proyecto de un portfolio de tres piezas encadenadas sobre
el mismo hilo funcional: recepción, lote, doble unidad de medida y FEFO.

## El problema

[zgr-goods-receipt](https://github.com/alcaan16/zgr-goods-receipt) expone la recepción
de mercancía de una industria cárnica vía OData V4: cabecera de recepción, posiciones,
y lotes con fecha de caducidad y doble unidad de medida.
[cap-lot-traceability](https://github.com/alcaan16/cap-lot-traceability) traza el
consumo de esos lotes con lógica FEFO. Ninguno
de los dos llega a un sistema que actúe sobre la caducidad: ese es el hueco que cierra
esta integración.

El caso de negocio no es "sincronizar maestro de materiales" en abstracto: es tomar el
dato de lote y caducidad que la recepción ya produce, y entregarlo a un sistema que
haga algo con él. Mantiene el mismo hilo (lote, doble unidad, FEFO) corriendo por
los tres proyectos en vez de introducir un caso genérico sin relación con el resto.

## Arquitectura

![Vista completa del iFlow, flujo principal y Exception Subprocess](./docs/01-iflow-completo.png)

**Origen**: Start Timer, disparado manualmente durante el desarrollo. El Content
Modifier que le sigue inyecta el payload de origen (ver [`sample-data/`](./sample-data),
capturado con una llamada real a la API OData de recepción con `$expand` sobre
posiciones y lotes).

**Filtro**: [`01-filtrar-borradores.groovy`](./scripts/01-filtrar-borradores.groovy)
descarta las entidades en estado borrador (`IsActiveEntity: false`), que en un objeto
de negocio RAP con draft habilitado pueden aparecer junto a las activas.

**Mapeo**: [`02-mapea-formato-receptor.groovy`](./scripts/02-mapea-formato-receptor.groovy)
recorre la jerarquía Receipt → Item → Batch y produce un registro plano por lote, con
los campos que necesita el receptor. Tabla de correspondencias completa en
[`receiver/README.md`](./receiver/README.md).

**Entrega**: un paso Request Reply llama por HTTPS a la aplicación externa (ver
[`receiver/`](./receiver)), un receptor de alertas de vida útil que clasifica cada
lote en caducado / próximo a caducar / ok.

**Manejo de errores**: [`03-capturar-fallo.groovy`](./scripts/03-capturar-fallo.groovy)
vive en una Exception Subprocess separada. Cualquier fallo no capturado en el flujo
principal (típicamente, que el receptor no responda) salta aquí en vez de dejar el
mensaje en un estado indefinido.

## Decisiones de diseño y limitaciones conocidas

**El origen es un payload de muestra, no un sondeo en vivo.** Exponer la API de
recepción para consumo externo por OAuth2 requiere una Communication Arrangement,
que en SAP Cloud es tarea de administrador, no de desarrollador. El tenant usado
para este proyecto es compartido y de uso formativo, sin ese nivel de acceso. En
lugar de simular un origen inventado, el Content Modifier usa una respuesta real
capturada de la API (`$expand=_Item($expand=_Batch)`), con los mismos datos, el
mismo borrador colándose en la respuesta, y el mismo trabajo de filtrado que
tendría un origen en vivo. En un sistema con permisos administrativos, sustituir
este paso por un OData Adapter con sondeo programado no afecta a nada del resto
del flujo.

**La entrega, en cambio, sí es una llamada real.** El receptor corre en local y se
expone a Internet con un túnel de `ngrok`; no hay ninguna restricción de permisos
en ese lado. La llamada HTTPS del iFlow sale de la nube de Integration Suite, cruza
Internet, y llega a un proceso corriendo en un portátil, igual de real que llegar
a cualquier otro servicio expuesto.

**Los códigos de estado no viajan al receptor.** `OverallStatus`, `ItemStatus` y
`BatchStatus` llegan como códigos de un carácter. Su significado está documentado en
[`zgr-goods-receipt/docs/reglas-negocio.md`](https://github.com/alcaan16/zgr-goods-receipt/blob/main/docs/reglas-negocio.md)
(por ejemplo, lote `1` Libre y `2` Bloqueado), pero el receptor solo clasifica por
fecha de caducidad, así que el mapeo no los usa. Si el receptor tuviera que descartar
lotes bloqueados, bastaría con añadir `BatchStatus` al script 02.

**`Batch.ReceiptUuid` no es fiable en entidades activas.** En la respuesta de la API,
ese campo llega a `00000000-0000-0000-0000-000000000000` en registros activos,
solo se rellena correctamente en borradores. No afecta a este flujo porque la
jerarquía anidada del payload ya resuelve la relación sin depender de ese campo,
pero queda documentado como comportamiento observado, no asumido.

**Por qué el mensaje acaba en Completed y qué cambiaría en producción.** En la
prueba, la Exception Subprocess atrapa el fallo y el mensaje termina en Completed:
lo que se quería comprobar era que el error no rompe el flujo y queda registrado con
su causa. En un escenario real eso no basta, porque un fallo de entrega en verde no
avisa a nadie. Terminaría con un Error End Event para que el monitor lo marque como
Failed, o guardaría el mensaje en una cola JMS con reintentos, y avisaría por correo
a soporte.

## Cómo ejecutarlo

1. `cd receiver && npm install && npm start`: instrucciones completas en
   [`receiver/README.md`](./receiver/README.md).
2. Exponer el puerto local con `ngrok http 3000` y copiar la URL pública.
3. En el iFlow, pegar esa URL (más `/api/receipts`) en la configuración del
   HTTPS Receiver.
4. Desplegar y disparar el Start Timer manualmente desde Integration Suite.
5. Confirmar en el log del receptor que llegan los lotes con su clasificación
   de caducidad.

## Capturas

**Ejecución exitosa**: los cinco pasos del flujo principal, sin ningún fallo:

![Run Steps de una ejecución sin errores](./docs/02-run-steps-exitoso.png)

**El receptor recibiendo datos reales**: los tres lotes de la muestra, clasificados:

![Terminal del receptor con los lotes clasificados](./docs/03-receptor-terminal.png)

**Un fallo real, absorbido de verdad.** Con el receptor detenido a propósito, la
llamada HTTP falló y la ejecución saltó a la Exception Subprocess: se ve el paso
`HTTP` marcado en rojo seguido de `Capturar fallo` ejecutándose sin error:

![Run Steps con el fallo capturado por la Exception Subprocess](./docs/04a-fallo-capturado.png)

Pese a ese fallo interno, el mensaje se registró como **Completed**, no como Failed:
la prueba de que el error quedó controlado en vez de silencioso:

![Mensaje marcado como Completed en el monitor pese al fallo interno](./docs/04b-mensaje-completed.png)

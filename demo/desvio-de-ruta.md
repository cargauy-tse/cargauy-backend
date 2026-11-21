# Demo de desvío de ruta

## Guía

| | Dirección | Coordenadas |
|---|---|---|
| Origen | Puerto de Montevideo, Rambla 25 de Agosto de 1825, Montevideo | -34.9040, -56.2115 |
| Destino | Terminal Buquebus Colonia, Av. Buenos Aires y Manuel Lobo, Colonia del Sacramento | -34.4717, -57.8441 |

- Vehículo: SCK7354 (Volvo FH 460, Transportes Rodo).
- Fecha: la del día de la demo.
- Ruta esperada: por Ruta 1 (unos 180 km).

## Recorrido

El nodo de tracking reporta 59 posiciones: sale por la Rambla 25 de Agosto, Rambla Sud América y Ruta Hugo Batalla hasta la Ruta 1, y entra a Colonia por Av. Roosevelt y Av. Buenos Aires.

Desvío: cerca del km 121 deja la Ruta 1 por la Ruta 53, entra a Nueva Helvecia, vuelve por la Ruta 52 y Colonia Valdense y retoma la Ruta 1. Son 13 posiciones a entre 650 m y 4,2 km de la ruta esperada.

## Pasos

1. Backoffice: poner la tolerancia de desvío de ruta en 100 m (los puntos salen de OpenStreetMap y pueden quedar a unos metros del trazado de Google).
2. Frontoffice: crear la guía con el origen y el destino de arriba.
3. App: con el emulador en el origen (`sistema-tracking/demo/recorrido-demo.gpx`), registrar el inicio del viaje.
4. Correr `demo/desvio-de-ruta.sh` y reproducir el GPX en el emulador al mismo tiempo (a 1x).
5. A los 30 segundos, cuando termina el recorrido, registrar el fin del viaje.
6. Se registra la infracción DESVIO_DE_RUTA y el recorrido de la guía marca fuera de ruta las 13 posiciones del desvío.

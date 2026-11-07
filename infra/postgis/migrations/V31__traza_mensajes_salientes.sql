-- Traza de la operacion que encolo el mensaje (header W3C traceparent). El
-- publicador la manda como header de Kafka y el consumidor la continua, asi
-- los logs de lo que procesa el mensaje tienen el mismo traceId que los de la
-- request que lo origino. Null si se encolo fuera de una operacion trazada.
alter table mensajes_salientes
    add column traceparent varchar(255);

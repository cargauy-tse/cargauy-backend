package uy.carga.tse.logica.infraccion;

/** El acta de una infraccion en PDF, con el nombre para descargarla. */
public record ActaInfraccion(String nombreArchivo, byte[] contenido) {}

package uy.carga.tse.logica.pesaje;

import java.util.List;

/**
 * Resultado de pedir pesajes a todos los nodos de balanzas.
 *
 * @param pesajes           los de los nodos que respondieron, ordenados por
 *                          instante
 * @param nodosSinRespuesta nombres de los nodos que no respondieron (vacio si
 *                          respondieron todos)
 */
public record ConsultaPesajes(
    List<Pesaje> pesajes,
    List<String> nodosSinRespuesta
) {
    public ConsultaPesajes {
        pesajes = List.copyOf(pesajes);
        nodosSinRespuesta = List.copyOf(nodosSinRespuesta);
    }

    /** Respondieron todos los nodos. */
    public boolean completa() {
        return nodosSinRespuesta.isEmpty();
    }
}

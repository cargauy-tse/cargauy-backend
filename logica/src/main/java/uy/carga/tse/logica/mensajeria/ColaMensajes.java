package uy.carga.tse.logica.mensajeria;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import uy.carga.tse.datatypes.traza.Traza;
import uy.carga.tse.entidades.MensajeSaliente;

/**
 * Encola un mensaje para Kafka en la transaccion en curso. No lo publica: lo
 * deja en la outbox y lo publica {@link PublicadorMensajes} despues del
 * commit. Asi el mensaje existe si y solo si el cambio que lo origina se
 * confirmo.
 * <p>
 * Guarda la traza de la operacion en curso, para que quien consuma el
 * mensaje la continue.
 */
@ApplicationScoped
public class ColaMensajes {

    @Inject
    MensajeSalienteRepositorio repositorio;

    public void encolar(String topico, String clave, String valor) {
        MensajeSaliente mensaje = new MensajeSaliente();
        mensaje.setTopico(topico);
        mensaje.setClave(clave);
        mensaje.setValor(valor);
        mensaje.setTraceparent(Traza.traceparentActual());
        repositorio.insert(mensaje);
    }
}

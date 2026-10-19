package uy.carga.tse.entidades;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import lombok.NoArgsConstructor;
import uy.carga.tse.entidades.enums.EtapaEvento;

@Entity
@DiscriminatorValue("INICIO")
@NoArgsConstructor
public class EventoInicio extends EventoViaje {

    @Override
    public EtapaEvento etapa() {
        return EtapaEvento.APERTURA;
    }
}

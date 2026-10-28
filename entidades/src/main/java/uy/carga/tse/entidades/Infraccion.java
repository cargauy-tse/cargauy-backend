package uy.carga.tse.entidades;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;

@Entity
@Table(name = "infracciones")
@Getter
@Setter
@NoArgsConstructor
public class Infraccion extends EntidadBase {

    // Sin setter: solo cambia por cambiarEstado, que respeta el ciclo de vida
    @Setter(AccessLevel.NONE)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EstadoInfraccion estado = EstadoInfraccion.NOTIFICADA;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TipoInfraccion tipo;

    // Identifica el hecho que origino la infraccion (ej.
    // EXCESO_DE_CARGA_EXPLICITO:SAB1234:<id del pesaje>). Es unica: si se
    // reprocesa el mismo evento no se genera otro caso
    @Column(name = "clave_hecho", nullable = false, unique = true)
    private String claveHecho;

    // Documento JSON libre, la estructura depende del tipo de infraccion
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> evidencia;

    // Hasta cuando la empresa puede presentar el descargo. Se fija al
    // notificar, para que un cambio posterior de la configuracion no mueva el
    // plazo de los casos ya notificados
    @Column(name = "limite_descargo")
    private Instant limiteDescargo;

    // Bloqueo optimista: dos funcionarios no pueden resolver el mismo caso a
    // la vez, ni resolverlo mientras se presenta el descargo
    @Setter(AccessLevel.NONE)
    @Version
    @Column(nullable = false)
    private long version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "empresa_id", nullable = false)
    private Empresa empresa;

    // Nullable: hay infracciones (ej. ViajeSinGuia) que pueden no resolver un
    // vehiculo
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vehiculo_id")
    private Vehiculo vehiculo;

    // La recurrente para la que se conto; null mientras no se conto para
    // ninguna (solo las confirmadas se cuentan)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "infraccion_recurrente_id")
    private InfraccionRecurrente infraccionRecurrente;

    @OneToOne(mappedBy = "infraccion", cascade = CascadeType.ALL)
    private Descargo descargo;

    @OneToOne(mappedBy = "infraccion", cascade = CascadeType.ALL)
    private Resolucion resolucion;

    @OneToMany(mappedBy = "infraccion")
    private List<AuditoriaInfraccion> auditorias = new ArrayList<>();

    @OneToMany(mappedBy = "infraccion")
    private List<Notificacion> notificaciones = new ArrayList<>();

    /**
     * Lleva el caso al estado destino.
     *
     * @throws TransicionInvalidaException si el ciclo de vida no la preve
     */
    public void cambiarEstado(EstadoInfraccion destino) {
        if (!estado.puedePasarA(destino)) {
            throw new TransicionInvalidaException(estado, destino);
        }
        estado = destino;
    }
}

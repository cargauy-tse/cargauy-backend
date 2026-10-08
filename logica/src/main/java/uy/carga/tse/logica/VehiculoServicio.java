package uy.carga.tse.logica;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Vehiculo;

@Stateless
public class VehiculoServicio extends ServicioBase<Vehiculo> {

    @EJB
    private EmpresaServicio empresaServicio;

    public VehiculoServicio() {
        super(Vehiculo.class);
    }

    public Vehiculo crearVehiculo(Vehiculo vehiculo, UUID empresaId) {
        Empresa empresa = empresaServicio.obtener(empresaId);
        vehiculo.setMatricula(normalizar(vehiculo.getMatricula()));
        vehiculo.setEmpresa(empresa);
        return crear(vehiculo);
    }

    public Vehiculo modificarVehiculo(UUID id, Vehiculo datos) {
        Vehiculo vehiculo = obtener(id);
        vehiculo.setMatricula(normalizar(datos.getMatricula()));
        vehiculo.setMarca(datos.getMarca());
        vehiculo.setModelo(datos.getModelo());
        vehiculo.setPeso(datos.getPeso());
        vehiculo.setCapacidad(datos.getCapacidad());
        return actualizar(vehiculo);
    }

    public void eliminarVehiculo(UUID id) {
        eliminar(obtener(id));
    }

    public Page<Vehiculo> listarPorEmpresa(
        UUID empresaId,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        return listar(pageRequest, sorts, (cb, raiz) ->
            cb.equal(raiz.get("empresa").get("id"), empresaId)
        );
    }

    private static String normalizar(String matricula) {
        return matricula.trim().toUpperCase();
    }
}

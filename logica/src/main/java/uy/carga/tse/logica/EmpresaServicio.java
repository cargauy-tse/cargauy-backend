package uy.carga.tse.logica;

import jakarta.ejb.Stateless;
import java.util.UUID;
import uy.carga.tse.entidades.Empresa;

@Stateless
public class EmpresaServicio extends ServicioBase<Empresa> {

    public EmpresaServicio() {
        super(Empresa.class);
    }

    public Empresa crearEmpresa(Empresa empresa) {
        return crear(empresa);
    }

    public Empresa modificarEmpresa(UUID id, Empresa datos) {
        Empresa empresa = obtener(id);
        empresa.setNombre(datos.getNombre());
        empresa.setRazonSocial(datos.getRazonSocial());
        empresa.setNumero(datos.getNumero());
        empresa.setDireccion(datos.getDireccion());
        empresa.setRubro(datos.getRubro());
        return actualizar(empresa);
    }

    public void eliminarEmpresa(UUID id) {
        eliminar(obtener(id));
    }
}

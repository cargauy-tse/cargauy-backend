package uy.carga.tse.datatypes.permiso;

/** Resultado de validar el permiso de una empresa (consulta publica). */
public enum ResultadoValidacionPermiso {
    // El codigo coincide, la empresa esta activa y el permiso no vencio
    VIGENTE,
    // El codigo coincide pero el permiso ya vencio
    VENCIDO,
    // El codigo coincide pero la empresa fue dada de baja
    EMPRESA_DADA_DE_BAJA,
    // No hay una empresa con ese numero y ese codigo de validacion. No
    // distingue si el numero existe, para no revelar que empresas hay
    NO_ENCONTRADO,
}

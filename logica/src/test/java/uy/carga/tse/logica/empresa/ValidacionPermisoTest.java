package uy.carga.tse.logica.empresa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.permiso.ResultadoValidacionPermiso;
import uy.carga.tse.datatypes.permiso.ValidacionPermisoDto;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Permiso;
import uy.carga.tse.entidades.enums.Rubro;

class ValidacionPermisoTest {

    private static final String NUMERO = "210000000001";
    private static final String CODIGO = "MTOP-2026-ABC123";

    // 22/10/2026 a las 01:00 UTC: en Uruguay todavia es el 21/10
    private static final Instant AHORA = Instant.parse("2026-10-22T01:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 10, 21);

    private final EmpresaServicio servicio = new EmpresaServicio();
    private final Empresa empresa = conId(new Empresa());
    private final Permiso permiso = conId(new Permiso());

    @BeforeEach
    void preparar() {
        servicio.empresaRepositorio = mock(EmpresaRepositorio.class);
        servicio.permisoRepositorio = mock(PermisoRepositorio.class);
        servicio.reloj = Clock.fixed(AHORA, ZoneOffset.UTC);

        empresa.setNombre("Transportes del Sur");
        empresa.setNumero(NUMERO);
        empresa.setRubro(Rubro.ALIMENTOS);
        permiso.setCodigoValidacion(CODIGO);
        permiso.setFechaVencimiento(HOY.plusMonths(6));
        permiso.setEmpresa(empresa);
        permisosDeLaEmpresa(permiso);

        when(servicio.empresaRepositorio.porNumero(anyString())).thenReturn(
            Optional.empty()
        );
        when(servicio.empresaRepositorio.porNumero(NUMERO)).thenReturn(
            Optional.of(empresa)
        );
    }

    @Test
    void informaVigenteConLosDatosDeLaEmpresa() {
        ValidacionPermisoDto r = servicio.validarPermiso(NUMERO, CODIGO);

        assertEquals(ResultadoValidacionPermiso.VIGENTE, r.resultado());
        assertEquals("Transportes del Sur", r.nombreEmpresa());
        assertEquals(NUMERO, r.numeroEmpresa());
        assertEquals("ALIMENTOS", r.rubro());
        assertEquals(HOY.plusMonths(6), r.fechaVencimiento());
        assertEquals(HOY, r.fechaConsulta());
    }

    @Test
    void ignoraMayusculasYEspaciosDelCodigoYDelNumero() {
        ValidacionPermisoDto r = servicio.validarPermiso(
            "  " + NUMERO + " ",
            " mtop-2026-abc123 "
        );

        assertEquals(ResultadoValidacionPermiso.VIGENTE, r.resultado());
        verify(servicio.empresaRepositorio).porNumero(NUMERO);
    }

    @Test
    void elPermisoValeHastaElDiaDeVencimientoInclusiveEnHoraDeUruguay() {
        permiso.setFechaVencimiento(HOY);

        assertEquals(
            ResultadoValidacionPermiso.VIGENTE,
            servicio.validarPermiso(NUMERO, CODIGO).resultado()
        );
    }

    @Test
    void informaVencidoSiYaPasoLaFecha() {
        permiso.setFechaVencimiento(HOY.minusDays(1));

        ValidacionPermisoDto r = servicio.validarPermiso(NUMERO, CODIGO);

        assertEquals(ResultadoValidacionPermiso.VENCIDO, r.resultado());
        assertEquals(HOY.minusDays(1), r.fechaVencimiento());
    }

    @Test
    void informaLaBajaAunqueElPermisoNoHayaVencido() {
        empresa.setFechaBaja(AHORA.minusSeconds(3600));

        assertEquals(
            ResultadoValidacionPermiso.EMPRESA_DADA_DE_BAJA,
            servicio.validarPermiso(NUMERO, CODIGO).resultado()
        );
    }

    @Test
    void noEncuentraSiElCodigoNoCoincideYNoRevelaLaEmpresa() {
        ValidacionPermisoDto r = servicio.validarPermiso(NUMERO, "OTRO");

        assertEquals(ResultadoValidacionPermiso.NO_ENCONTRADO, r.resultado());
        assertNull(r.nombreEmpresa());
        assertNull(r.numeroEmpresa());
        assertNull(r.rubro());
        assertNull(r.fechaVencimiento());
        assertEquals(HOY, r.fechaConsulta());
    }

    @Test
    void noEncuentraSiElNumeroNoExiste() {
        assertEquals(
            ResultadoValidacionPermiso.NO_ENCONTRADO,
            servicio.validarPermiso("999", CODIGO).resultado()
        );
    }

    @Test
    void informaElPermisoQueTieneEseCodigoEntreVarios() {
        Permiso vencido = conId(new Permiso());
        vencido.setCodigoValidacion("MTOP-2025-VIEJO");
        vencido.setFechaVencimiento(HOY.minusDays(1));
        permisosDeLaEmpresa(permiso, vencido);

        ValidacionPermisoDto vigente = servicio.validarPermiso(NUMERO, CODIGO);
        ValidacionPermisoDto viejo = servicio.validarPermiso(
            NUMERO,
            "MTOP-2025-VIEJO"
        );

        assertEquals(ResultadoValidacionPermiso.VIGENTE, vigente.resultado());
        assertEquals(HOY.plusMonths(6), vigente.fechaVencimiento());
        assertEquals(ResultadoValidacionPermiso.VENCIDO, viejo.resultado());
        assertEquals(HOY.minusDays(1), viejo.fechaVencimiento());
    }

    @Test
    void noEncuentraSiLaEmpresaNoCargoPermisos() {
        permisosDeLaEmpresa();

        assertEquals(
            ResultadoValidacionPermiso.NO_ENCONTRADO,
            servicio.validarPermiso(NUMERO, CODIGO).resultado()
        );
    }

    @Test
    void codigoCoincideComparaSinMayusculasNiEspacios() {
        assertTrue(EmpresaServicio.codigoCoincide("Abc-1", " aBC-1"));
        assertFalse(EmpresaServicio.codigoCoincide("Abc-1", "Abc-2"));
        assertFalse(EmpresaServicio.codigoCoincide("Abc-1", "Abc-1x"));
        assertFalse(EmpresaServicio.codigoCoincide(null, "Abc-1"));
    }

    private void permisosDeLaEmpresa(Permiso... permisos) {
        when(
            servicio.permisoRepositorio.porEmpresa(empresa.getId())
        ).thenReturn(List.of(permisos));
    }
}

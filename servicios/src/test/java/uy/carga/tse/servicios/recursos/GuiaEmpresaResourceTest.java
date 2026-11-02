package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.data.Sort;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.chofer.ChoferDisponibleDto;
import uy.carga.tse.datatypes.guia.FiltroGuiaParams;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.logica.guia.GuiaServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class GuiaEmpresaResourceTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID GUIA = UUID.randomUUID();

    private final GuiaEmpresaResource recurso = new GuiaEmpresaResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.guiaServicio = mock(GuiaServicioLocal.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void listarPasaLaEmpresaLosFiltrosYElOrden() {
        FiltroGuiaParams filtro = new FiltroGuiaParams();
        filtro.setSearch("SBA");
        filtro.setEstado(List.of("EN_CURSO", "PENDIENTE"));
        ResumenGuiaDto guia = mock(ResumenGuiaDto.class);
        when(
            recurso.guiaServicio.listarPorEmpresa(
                eq(EMPRESA),
                eq("SBA"),
                eq(List.of("EN_CURSO", "PENDIENTE")),
                eq(List.of()),
                eq(List.of()),
                any(),
                eq(List.of(Sort.asc("pesoCarga")))
            )
        ).thenReturn(Recursos.pagina(List.of(guia)));

        assertEquals(
            List.of(guia),
            recurso
                .listar(EMPRESA, Recursos.params("pesoCarga"), filtro)
                .contenido()
        );
    }

    @Test
    void listarUsaLosCamposOrdenablesDeLasGuias() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(
                EMPRESA,
                Recursos.params("chofer"),
                new FiltroGuiaParams()
            )
        );
    }

    @Test
    void disponiblesDelegan() {
        List<ResumenVehiculoDto> vehiculos = List.of(
            mock(ResumenVehiculoDto.class)
        );
        List<ChoferDisponibleDto> choferes = List.of(
            mock(ChoferDisponibleDto.class)
        );
        BigDecimal peso = new BigDecimal("15000");
        when(
            recurso.guiaServicio.vehiculosDisponibles(
                EMPRESA,
                "2026-11-01",
                peso,
                GUIA
            )
        ).thenReturn(vehiculos);
        when(
            recurso.guiaServicio.choferesDisponibles(
                EMPRESA,
                "2026-11-01",
                null
            )
        ).thenReturn(choferes);

        assertSame(
            vehiculos,
            recurso.vehiculosDisponibles(EMPRESA, "2026-11-01", peso, GUIA)
        );
        assertSame(
            choferes,
            recurso.choferesDisponibles(EMPRESA, "2026-11-01", null)
        );
    }
}

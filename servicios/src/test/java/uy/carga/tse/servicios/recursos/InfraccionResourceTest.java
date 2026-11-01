package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.infraccion.CrearDescargoDto;
import uy.carga.tse.datatypes.infraccion.DetalleInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResolverInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionDto;
import uy.carga.tse.logica.infraccion.ActaInfraccion;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class InfraccionResourceTest {

    private static final UUID ID = UUID.randomUUID();
    private static final UUID EMPRESA = UUID.randomUUID();

    private final InfraccionResource recurso = new InfraccionResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.infraccionServicio = mock(InfraccionServicioLocal.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void laBandejaPasaLosFiltros() {
        ResumenInfraccionDto infraccion = mock(ResumenInfraccionDto.class);
        when(
            recurso.infraccionServicio.bandeja(
                eq("NOTIFICADA"),
                eq("EXCESO_PESO"),
                eq(EMPRESA),
                any()
            )
        ).thenReturn(Recursos.pagina(List.of(infraccion)));

        assertEquals(
            List.of(infraccion),
            recurso
                .bandeja(
                    "NOTIFICADA",
                    "EXCESO_PESO",
                    EMPRESA,
                    Recursos.params()
                )
                .contenido()
        );
    }

    @Test
    void laBandejaTieneOrdenFijo() {
        assertThrows(BadRequestException.class, () ->
            recurso.bandeja(null, null, null, Recursos.params("creado,desc"))
        );
        verifyNoInteractions(recurso.infraccionServicio);
    }

    @Test
    void elActaSeDescargaComoAdjuntoSinCache() {
        byte[] pdf = { 0x25, 0x50, 0x44, 0x46 };
        when(recurso.infraccionServicio.acta(ID)).thenReturn(
            new ActaInfraccion("acta-123.pdf", pdf)
        );

        Response r = recurso.descargarActa(ID);

        assertEquals(200, r.getStatus());
        assertArrayEquals(pdf, (byte[]) r.getEntity());
        assertEquals(
            "attachment; filename=\"acta-123.pdf\"",
            r.getHeaderString(HttpHeaders.CONTENT_DISPOSITION)
        );
        assertEquals("no-store", r.getHeaderString(HttpHeaders.CACHE_CONTROL));
    }

    @Test
    void obtenerDescargoYResolucionDelegan() {
        DetalleInfraccionDto detalle = mock(DetalleInfraccionDto.class);
        CrearDescargoDto descargo = mock(CrearDescargoDto.class);
        ResolverInfraccionDto resolucion = mock(ResolverInfraccionDto.class);
        when(recurso.infraccionServicio.obtener(ID)).thenReturn(detalle);
        when(
            recurso.infraccionServicio.presentarDescargo(ID, descargo)
        ).thenReturn(detalle);
        when(recurso.infraccionServicio.resolver(ID, resolucion)).thenReturn(
            detalle
        );

        assertSame(detalle, recurso.obtener(ID));
        assertSame(detalle, recurso.presentarDescargo(ID, descargo));
        assertSame(detalle, recurso.resolver(ID, resolucion));
    }
}

-- Datos de desarrollo (NO es una migracion de Flyway: no se aplica solo). Lo
-- corre seed.sh junto con los eventos de tracking (mongodb.js) y el contenido
-- de los archivos (archivos/). Idempotente.
--
-- Las fechas son relativas al dia (huso Montevideo) en que se corre por
-- primera vez: las guias pasadas quedan en el pasado y las pendientes en el
-- futuro. Los horarios tienen que coincidir con los de mongodb.js.
--
-- Usuarios internos (contrasenia "password", PBKDF2WithHmacSHA256, mismo
-- formato que HashContrasenia):
--   12345678 Admin Sistemas           administrador
--   38745127 Mariana Pereira Sosa     autoridad
--   41286306 Diego Fernandez Olivera  funcionario
--   45602176 Lucia Rodriguez Mendez   funcionario
-- Usuarios de empresa (sin contrasenia, entran por gub.uy):
--   Transportes Rodo:  encargados 47913585, 55629463, choferes 46829131, 50234764,
--                      43178953, 51862047, 44027191
--   Fletes Nortenos:   encargado 39650414, choferes 37581601, 52418732,
--                      48756025, 40395180, 53109471
--
-- Transportes Rodo tiene permiso de empresa, 3 vehiculos y 9 guias:
--   SBN4821  todo vigente
--   SCK7354  todo vigente
--   IAD2196  PNC vencido hace 20 dias (ITV vigente)
--   G1 hace 18 dias  Montevideo -> Paysandu (Ruta 3)   SBN4821  FINALIZADA
--   G2 hace 12 dias  Montevideo -> Rivera (Ruta 5)     SCK7354  FINALIZADA, con incidente
--   G3 hace 9 dias   Salto -> Montevideo (Ruta 3)      IAD2196  FINALIZADA, con el PNC vencido
--   G4 hace 5 dias   Montevideo -> Colonia (Ruta 1)    SCK7354  FINALIZADA, desvio por Tarariras
--   G5 en 2 dias     Montevideo -> Salto               SBN4821  PENDIENTE
--   G6 en 5 dias     Montevideo -> Melo                SCK7354  PENDIENTE
--   G7 hace 4 dias   Montevideo -> Mercedes (Ruta 1)   SBN4821  FINALIZADA, con una segunda carga de mas
--   G8 hace 15 dias  Montevideo -> Durazno (Ruta 5)    SCK7354  FINALIZADA, bajo carga en Florida sin avisar
--   G9 hace 25 dias  Paysandu -> Montevideo (Ruta 3)   IAD2196  FINALIZADA, descarga mal registrada
-- e infracciones:
--   VIAJE_SIN_GUIA                     SBN4821 hace 3 dias (Montevideo -> Minas sin guia), NOTIFICADA
--   VEHICULO_SIN_HABILITACION_VIGENTE  G3, con descargo, CONFIRMADA
--   DESVIO_DE_RUTA                     G4, con descargo, DESESTIMADA
--   EXCESO_DE_CARGA_EXPLICITO          SBN4821 en G7 (balanza de Ruta 1), con descargo, EN_DESCARGO
--   EXCESO_DE_CARGA_IMPLICITO          G7, NOTIFICADA
--   EVENTO_NO_NOTIFICADO               G8, sin descargo, CONFIRMADA
--   SECUENCIA_DE_EVENTOS_IMPOSIBLE     G9, con descargo, DESESTIMADA
--   VIAJE_SIN_GUIA x5                  hace 75, 61, 47, 33 y 20 dias, CONFIRMADAS
--                                      (dos sin descargo, tres con descargo)
-- y la infraccion recurrente VIAJE_SIN_GUIA_RECURRENTE que se detecto hace
-- 12 dias, al confirmarse la quinta, con esas cinco infracciones.
-- Fletes Nortenos solo tiene su encargado y sus choferes.
--
-- Al final se carga volumen para la informacion publica, el backoffice y el
-- dashboard. La informacion publica solo publica valores con al menos 5
-- empresas (AC05, con supresion secundaria, ver TablaAgregada) y el inicio
-- no muestra una seccion si le falta algun valor; con esto todas las celdas
-- de las cuatro tablas tienen 5 empresas o mas, ninguna en cero:
--
--   Empresas por rubro: 60 empresas ficticias repartidas en los 6 rubros
--     (AGROPECUARIO 13, ALIMENTOS 11, COMBUSTIBLES 7, CONSTRUCCION 10,
--     FORESTAL 9, OTRO 10), con flotas de 2 a 18 vehiculos (412 en total),
--     PNC e ITV (algunos vencidos) y ~500 choferes (sin contrasenia). Dos
--     estan dadas de baja (no cuentan en la tabla, sus viajes si).
--   Viajes por mes: guias FINALIZADAS de los ultimos 13 meses, con
--     estacionalidad por rubro (cosecha en otonio, licencia de la
--     construccion en enero, fin de anio en alimentos) y un leve crecimiento.
--     Tres empresas empezaron a operar hace 3, 5 y 8 meses. Ademas algunas
--     NO_REALIZADAS y PENDIENTES para los proximos 10 dias.
--   Viajes por tipo de carga: segun el rubro (granel en agro y construccion,
--     refrigerada en alimentos, peligrosa en combustibles y quimicos).
--   Infracciones por tipo: los 7 tipos, sacadas de las guias segun el perfil
--     de cada empresa (cumplidora a reincidente), con descargo, resolucion de
--     los funcionarios y auditoria. Ninguna empresa tiene mas de 4 del mismo
--     tipo (no dispararian una infraccion recurrente). Asi las de Transportes
--     Rodo no quedan solas en su celda.
--
-- Las estadisticas publicas se recalculan cada 5 minutos.
--
-- Para probar la validacion de permisos (numero de empresa / codigo):
--   214587320019 / TRC-7F3K-92QD   -> vigente (Transportes Rodo)
--   212047290017 / 0DFA-C0C4-2758  -> vigente (Agrotransportes del Litoral)
--   217283740012 / 5FC9-518E-542B  -> vencido (Cargas Rio Negro)
--   216891600010 / 173E-F18A-121B  -> empresa dada de baja (Logistica Obra Plus)
--   212472900010 / cualquiera      -> no encontrado (Fletes del Yi no cargo permiso)
--
--   infra/seed/seed.sh

begin;

-- Dia de hoy en Montevideo (la sesion suele estar en UTC: entre las 21 y las
-- 00 de Montevideo, current_date ya adelanto al dia siguiente)
create function pg_temp.dia(dias integer) returns date
language sql stable as $$
    select (now() at time zone 'America/Montevideo')::date + dias
$$;

-- Hora local de Montevideo de ese dia, como instante
create function pg_temp.ts(dias integer, hora time) returns timestamptz
language sql stable as $$
    select (pg_temp.dia(dias) + hora) at time zone 'America/Montevideo'
$$;

-- Instante como texto, mismo formato que Instant.toString()
create function pg_temp.instante(t timestamptz) returns text
language sql immutable as $$
    select to_char(t at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')
$$;

-- Evidencia de las infracciones: las posiciones de tracking que genera
-- mongodb.js, en el formato de PosicionTracking.aEvidencia. Una cada 5
-- minutos entre desde y hasta (inclusive), repartidas a velocidad constante
-- sobre el recorrido (interpolacion plana en grados, como puntos() de
-- mongodb.js). Un recorrido de un solo punto es el vehiculo parado
create function pg_temp.posiciones(matricula text, recorrido geometry, desde timestamptz, hasta timestamptz) returns jsonb
language sql immutable as $$
    select jsonb_agg(jsonb_build_object(
               'matricula', matricula,
               'timestamp', pg_temp.instante(desde + n * interval '5 minutes'),
               'ubicacion', jsonb_build_object(
                   'latitud', round(ST_Y(p)::numeric, 6)::float8,
                   'longitud', round(ST_X(p)::numeric, 6)::float8))
           order by n)
    from (select round(extract(epoch from hasta - desde) / 300)::integer as cantidad) c,
         generate_series(0, c.cantidad) as n,
         lateral (select case when GeometryType(recorrido) = 'POINT' then recorrido
                              else ST_LineInterpolatePoint(recorrido, n::float8 / c.cantidad) end as p) x
$$;

-- Posiciones de un viaje por etapas (puntosViaje de mongodb.js): cada etapa
-- va desde el fin de la anterior y su primer punto no se repite
create function pg_temp.posiciones_viaje(matricula text, desde timestamptz, hastas timestamptz[], recorridos geometry[]) returns jsonb
language plpgsql immutable as $$
declare
    resultado jsonb := '[]';
    inicio timestamptz := desde;
    etapa jsonb;
begin
    for i in 1 .. array_length(hastas, 1) loop
        etapa := pg_temp.posiciones(matricula, recorridos[i], inicio, hastas[i]);
        if i > 1 then
            etapa := jsonb_path_query_array(etapa, '$[1 to last]');
        end if;
        resultado := resultado || etapa;
        inicio := hastas[i];
    end loop;
    return resultado;
end
$$;

-- Distancia en metros de una posicion al trazado, igual que
-- Polilineas.distanciaMetros: cada tramo proyectado en un plano tangente
-- centrado en el punto
create function pg_temp.distancia_metros(posicion jsonb, trazado geometry) returns float8
language sql immutable as $$
    with p as (
        select (posicion -> 'ubicacion' ->> 'longitud')::float8 as x0,
               (posicion -> 'ubicacion' ->> 'latitud')::float8 as y0
    ), v as (
        select (d).path[1] as i, ST_X((d).geom) as x, ST_Y((d).geom) as y
        from ST_DumpPoints(trazado) d
    ), s as (
        select radians(a.x - x0) * cos(radians(y0)) * 6371008.8 as ax,
               radians(a.y - y0) * 6371008.8 as ay,
               radians(b.x - x0) * cos(radians(y0)) * 6371008.8 as bx,
               radians(b.y - y0) * 6371008.8 as by_
        from p, v a join v b on b.i = a.i + 1
    )
    select min(sqrt((ax + t * (bx - ax)) ^ 2 + (ay + t * (by_ - ay)) ^ 2))
    from s, lateral (
        select case when (bx - ax) ^ 2 + (by_ - ay) ^ 2 = 0 then 0
                    else greatest(0, least(1, -(ax * (bx - ax) + ay * (by_ - ay)) / ((bx - ax) ^ 2 + (by_ - ay) ^ 2)))
               end as t
    ) tt
$$;

-- Evidencia de VIAJE_SIN_GUIA (AuditoriaTrackingJob): las posiciones del
-- vehiculo en el dia
create function pg_temp.evidencia_viaje_sin_guia(matricula text, dias integer, recorrido geometry, desde time, hasta time) returns jsonb
language sql stable as $$
    select jsonb_build_object(
               'matricula', matricula,
               'fecha', pg_temp.dia(dias)::text,
               'cantidadEventosTracking', jsonb_array_length(e),
               'eventosTracking', e)
    from pg_temp.posiciones(matricula, recorrido, pg_temp.ts(dias, desde), pg_temp.ts(dias, hasta)) e
$$;

-- Evidencia de VEHICULO_SIN_HABILITACION_VIGENTE (AuditoriaTrackingJob): los
-- vencimientos del PNC y la ITV y las posiciones del vehiculo en el dia
create function pg_temp.evidencia_sin_habilitacion(matricula text, dias integer, vencimiento_pnc date, vencimiento_itv date, posiciones jsonb) returns jsonb
language sql stable as $$
    select jsonb_build_object(
               'matricula', matricula,
               'fecha', pg_temp.dia(dias)::text,
               'vencimientoPermisoNacionalDeCirculacion', vencimiento_pnc::text,
               'permisoNacionalDeCirculacionVigente', vencimiento_pnc >= pg_temp.dia(dias),
               'vencimientoInspeccionTecnicaVehicular', vencimiento_itv::text,
               'inspeccionTecnicaVehicularVigente', vencimiento_itv >= pg_temp.dia(dias),
               'cantidadEventosTracking', jsonb_array_length(posiciones),
               'eventosTracking', posiciones)
$$;

-- Evidencia de DESVIO_DE_RUTA (ReglasAuditoriaViaje.desvioDeRuta): las
-- posiciones entre el inicio y el fin del viaje contra la ruta esperada de la
-- guia, con la tolerancia de la configuracion. La ruta esperada va como
-- Encoded Polyline (Polilineas.codificar)
create function pg_temp.evidencia_desvio(guia uuid, matricula text, inicio timestamptz, fin timestamptz, posiciones jsonb) returns jsonb
language sql stable as $$
    with c as (
        select tolerancia_desvio_ruta as tolerancia from configuraciones_sistema limit 1
    ), e as (
        select x.ord, x.p, pg_temp.distancia_metros(x.p, r.trazado::geometry) as d
        from rutas_guia r, jsonb_array_elements(posiciones) with ordinality as x(p, ord)
        where r.guia_id = guia
    )
    select jsonb_build_object(
               'guiaId', guia::text,
               'matricula', matricula,
               'inicioViaje', pg_temp.instante(inicio),
               'finViaje', pg_temp.instante(fin),
               'toleranciaMetros', c.tolerancia,
               'mayorDesvioMetros', round(max(e.d)::numeric, 2),
               'posicionesFueraDeTolerancia', count(*) filter (where e.d > c.tolerancia),
               'posicionesAuditadas', count(*),
               'rutaEsperada', (select ST_AsEncodedPolyline(r.trazado::geometry, 5) from rutas_guia r where r.guia_id = guia),
               'eventosTracking', jsonb_agg(e.p || jsonb_build_object('fueraDeTolerancia', e.d > c.tolerancia) order by e.ord))
    from e, c
    group by c.tolerancia
$$;

-- Evento de viaje en la evidencia (ReglasAuditoriaViaje.evento)
create function pg_temp.evento_evidencia(evento uuid) returns jsonb
language sql stable as $$
    select jsonb_build_object(
               'id', e.id::text,
               'tipo', e.tipo_evento,
               'timestamp', pg_temp.instante(e.timestamp),
               'guiaId', g.id::text,
               'fechaGuia', g.fecha::text,
               'ubicacion', case when e.ubicacion is null then null
                                 else jsonb_build_object('latitud', ST_Y(e.ubicacion::geometry),
                                                         'longitud', ST_X(e.ubicacion::geometry)) end,
               'peso', e.peso)
    from eventos_viaje e join guias g on g.id = e.guia_id
    where e.id = evento
$$;

create function pg_temp.eventos_evidencia(eventos uuid[]) returns jsonb
language sql stable as $$
    select coalesce(jsonb_agg(pg_temp.evento_evidencia(x.id) order by x.ord), '[]')
    from unnest(eventos) with ordinality as x(id, ord)
$$;

-- Carga que dejan los eventos: las cargas suman y las descargas restan
create function pg_temp.carga(eventos uuid[]) returns numeric
language sql stable as $$
    select coalesce(sum(case when tipo_evento = 'CARGA' then peso else -peso end), 0)
    from eventos_viaje where id = any(eventos) and peso is not null
$$;

-- Base de la evidencia de un viaje (ReglasAuditoriaViaje.evidenciaBase)
create function pg_temp.evidencia_viaje(guia uuid) returns jsonb
language sql stable as $$
    select jsonb_build_object(
               'guiaId', g.id::text,
               'matricula', v.matricula,
               'inicioViaje', pg_temp.instante(i.timestamp),
               'finViaje', pg_temp.instante(f.timestamp))
    from guias g
    join vehiculos v on v.id = g.vehiculo_id
    join eventos_viaje i on i.guia_id = g.id and i.tipo_evento = 'INICIO'
    join eventos_viaje f on f.guia_id = g.id and f.tipo_evento = 'FIN'
    where g.id = guia
$$;

-- Evidencia de EXCESO_DE_CARGA_EXPLICITO (AuditoriaPesaje.infraccion): el
-- pesaje mas pesado del dia contra tara + capacidad + tolerancia
create function pg_temp.evidencia_exceso_explicito(vehiculo text, fecha_pesaje timestamptz, peso_registrado numeric) returns jsonb
language sql stable as $$
    select jsonb_build_object(
               'matricula', v.matricula,
               'fechaPesaje', pg_temp.instante(fecha_pesaje),
               'pesoRegistrado', peso_registrado,
               'pesoVehiculo', v.peso,
               'capacidad', v.capacidad,
               'toleranciaKg', c.tolerancia_exceso_carga,
               'pesoMaximoPermitido', v.peso + v.capacidad + c.tolerancia_exceso_carga,
               'exceso', peso_registrado - (v.peso + v.capacidad + c.tolerancia_exceso_carga))
    from vehiculos v, (select tolerancia_exceso_carga from configuraciones_sistema limit 1) c
    where v.matricula = vehiculo
$$;

-- Evidencia de EXCESO_DE_CARGA_IMPLICITO (ReglasAuditoriaViaje.excesoImplicito):
-- las cargas y descargas hasta el momento de mayor carga
create function pg_temp.evidencia_exceso_implicito(guia uuid, eventos uuid[]) returns jsonb
language sql stable as $$
    select pg_temp.evidencia_viaje(guia) || jsonb_build_object(
               'eventos', pg_temp.eventos_evidencia(eventos),
               'cargaAcumulada', pg_temp.carga(eventos),
               'pesoVehiculo', v.peso,
               'capacidad', v.capacidad,
               'toleranciaKg', c.tolerancia_exceso_carga,
               'cargaMaximaPermitida', v.capacidad + c.tolerancia_exceso_carga,
               'exceso', pg_temp.carga(eventos) - (v.capacidad + c.tolerancia_exceso_carga))
    from guias g join vehiculos v on v.id = g.vehiculo_id,
         (select tolerancia_exceso_carga from configuraciones_sistema limit 1) c
    where g.id = guia
$$;

-- Evidencia de EVENTO_NO_NOTIFICADO (ReglasAuditoriaViaje.eventoNoNotificado):
-- dos pesajes consecutivos del viaje y los eventos entre ellos
create function pg_temp.evidencia_evento_no_notificado(guia uuid, anterior timestamptz, peso_anterior numeric,
                                                       siguiente timestamptz, peso_siguiente numeric) returns jsonb
language sql stable as $$
    select pg_temp.evidencia_viaje(guia) || jsonb_build_object(
               'pesajeAnterior', jsonb_build_object('fecha', pg_temp.instante(anterior), 'peso', peso_anterior),
               'pesajeSiguiente', jsonb_build_object('fecha', pg_temp.instante(siguiente), 'peso', peso_siguiente),
               'diferencia', peso_siguiente - peso_anterior,
               'toleranciaKg', c.tolerancia_diferencia_peso_balanzas,
               'eventos', pg_temp.eventos_evidencia(array(
                   select id from eventos_viaje
                   where guia_id = guia and timestamp > anterior and timestamp <= siguiente
                   order by timestamp)))
    from (select tolerancia_diferencia_peso_balanzas from configuraciones_sistema limit 1) c
$$;

-- Evidencia de SECUENCIA_DE_EVENTOS_IMPOSIBLE (ReglasAuditoriaViaje.secuenciaImposible)
-- con una inconsistencia: las cargas y descargas desde el inicio hasta la
-- descarga que supera lo que llevaba el vehiculo (el ultimo evento)
create function pg_temp.evidencia_secuencia_imposible(guia uuid, eventos uuid[]) returns jsonb
language sql stable as $$
    select pg_temp.evidencia_viaje(guia) || jsonb_build_object(
               'inconsistencias', jsonb_build_array(jsonb_build_object(
                   'cargaAntes', pg_temp.carga(eventos[1:array_length(eventos, 1) - 1]),
                   'pesoDescargado', (select peso from eventos_viaje where id = eventos[array_length(eventos, 1)]),
                   'eventos', pg_temp.eventos_evidencia(eventos))))
$$;

-- Usuarios
insert into usuarios (id, ci, nombre, apellido, email, contrasenia, fecha_nacimiento) values
  ('00000000-0000-0000-0000-000000000001', '12345678', 'Admin',     'Sistemas',          'admin@carga.uy',     'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1980-01-01'),
  ('00000000-0000-0000-0000-000000000002', '38745127', 'Mariana',   'Pereira Sosa',      'mpereira@carga.uy',  'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1976-04-18'),
  ('00000000-0000-0000-0000-000000000003', '41286306', 'Diego',     'Fernández Olivera', 'dfernandez@carga.uy', 'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1984-09-02'),
  ('00000000-0000-0000-0000-000000000004', '45602176', 'Lucía',     'Rodríguez Méndez',  'lrodriguez@carga.uy', 'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1990-12-11'),
  -- Encargados
  ('00000000-0000-0000-0000-000000000011', '47913585', 'Sebastián', 'Martínez Acosta',   'smartinez@transportesrodo.com.uy', null, '1982-06-25'),
  ('00000000-0000-0000-0000-000000000012', '39650414', 'Valentina', 'Silva Cabrera',     'vsilva@fletesnortenos.com.uy',     null, '1979-03-07'),
  ('00000000-0000-0000-0000-000000000013', '55629463', 'Nicolás',   'Estefan',           'nestefan@transportesrodo.com.uy',  null, '2000-01-01'),
  -- Choferes de Transportes Rodo
  ('00000000-0000-0000-0000-000000000021', '46829131', 'Juan Pablo', 'González Suárez',  'jpgonzalez@transportesrodo.com.uy', null, '1987-01-30'),
  ('00000000-0000-0000-0000-000000000022', '50234764', 'Martín',     'Rodríguez Techera', 'mrodriguez@transportesrodo.com.uy', null, '1993-08-14'),
  ('00000000-0000-0000-0000-000000000023', '43178953', 'Gonzalo',    'Núñez Bentancor',  'gnunez@transportesrodo.com.uy',     null, '1985-11-03'),
  ('00000000-0000-0000-0000-000000000024', '51862047', 'Federico',   'López Píriz',      'flopez@transportesrodo.com.uy',     null, '1995-05-21'),
  ('00000000-0000-0000-0000-000000000025', '44027191', 'Andrés',     'Sánchez Ferreira', 'asanchez@transportesrodo.com.uy',   null, '1983-02-16'),
  -- Choferes de Fletes Nortenos
  ('00000000-0000-0000-0000-000000000031', '37581601', 'Nicolás',    'Díaz Correa',      'ndiaz@fletesnortenos.com.uy',       null, '1975-10-09'),
  ('00000000-0000-0000-0000-000000000032', '52418732', 'Matías',     'Hernández Machado', 'mhernandez@fletesnortenos.com.uy', null, '1997-07-27'),
  ('00000000-0000-0000-0000-000000000033', '48756025', 'Pablo',      'Gómez Viera',      'pgomez@fletesnortenos.com.uy',      null, '1989-04-05'),
  ('00000000-0000-0000-0000-000000000034', '40395180', 'Rodrigo',    'Castro Larrosa',   'rcastro@fletesnortenos.com.uy',     null, '1981-12-19'),
  ('00000000-0000-0000-0000-000000000035', '53109471', 'Emiliano',   'Ramos De León',    'eramos@fletesnortenos.com.uy',      null, '1998-03-28')
on conflict do nothing;

insert into administradores (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001')
on conflict do nothing;

insert into autoridades (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000002')
on conflict do nothing;

insert into funcionarios (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000003'),
  ('10000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-000000000004')
on conflict do nothing;

insert into encargados_empresa (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000011', '00000000-0000-0000-0000-000000000011'),
  ('10000000-0000-0000-0000-000000000012', '00000000-0000-0000-0000-000000000012'),
  ('10000000-0000-0000-0000-000000000013', '00000000-0000-0000-0000-000000000013')
on conflict do nothing;

insert into choferes (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000021', '00000000-0000-0000-0000-000000000021'),
  ('10000000-0000-0000-0000-000000000022', '00000000-0000-0000-0000-000000000022'),
  ('10000000-0000-0000-0000-000000000023', '00000000-0000-0000-0000-000000000023'),
  ('10000000-0000-0000-0000-000000000024', '00000000-0000-0000-0000-000000000024'),
  ('10000000-0000-0000-0000-000000000025', '00000000-0000-0000-0000-000000000025'),
  ('10000000-0000-0000-0000-000000000031', '00000000-0000-0000-0000-000000000031'),
  ('10000000-0000-0000-0000-000000000032', '00000000-0000-0000-0000-000000000032'),
  ('10000000-0000-0000-0000-000000000033', '00000000-0000-0000-0000-000000000033'),
  ('10000000-0000-0000-0000-000000000034', '00000000-0000-0000-0000-000000000034'),
  ('10000000-0000-0000-0000-000000000035', '00000000-0000-0000-0000-000000000035')
on conflict do nothing;

-- Empresas
insert into empresas (id, numero, nombre, razon_social, direccion, rubro) values
  ('20000000-0000-0000-0000-000000000001', '214587320019', 'Transportes Rodó', 'Transportes Rodó S.A.',   'Camino Carrasco 5120, Montevideo', 'AGROPECUARIO'),
  ('20000000-0000-0000-0000-000000000002', '030215640012', 'Fletes Norteños',  'Fletes Norteños S.R.L.', 'Av. Sarandí 845, Rivera',          'FORESTAL')
on conflict do nothing;

insert into encargados_empresa_empresas (empresa_id, encargado_empresa_id) values
  ('20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000011'),
  ('20000000-0000-0000-0000-000000000002', '10000000-0000-0000-0000-000000000012'),
  ('20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000013')
on conflict do nothing;

insert into choferes_empresas (chofer_id, empresa_id) values
  ('10000000-0000-0000-0000-000000000021', '20000000-0000-0000-0000-000000000001'),
  ('10000000-0000-0000-0000-000000000022', '20000000-0000-0000-0000-000000000001'),
  ('10000000-0000-0000-0000-000000000023', '20000000-0000-0000-0000-000000000001'),
  ('10000000-0000-0000-0000-000000000024', '20000000-0000-0000-0000-000000000001'),
  ('10000000-0000-0000-0000-000000000025', '20000000-0000-0000-0000-000000000001'),
  ('10000000-0000-0000-0000-000000000031', '20000000-0000-0000-0000-000000000002'),
  ('10000000-0000-0000-0000-000000000032', '20000000-0000-0000-0000-000000000002'),
  ('10000000-0000-0000-0000-000000000033', '20000000-0000-0000-0000-000000000002'),
  ('10000000-0000-0000-0000-000000000034', '20000000-0000-0000-0000-000000000002'),
  ('10000000-0000-0000-0000-000000000035', '20000000-0000-0000-0000-000000000002')
on conflict do nothing;

-- Vehiculos de Transportes Rodo
insert into vehiculos (id, matricula, marca, modelo, capacidad, peso, empresa_id) values
  ('30000000-0000-0000-0000-000000000001', 'SBN4821', 'Scania',        'R 450',       30000.000, 9500.000, '20000000-0000-0000-0000-000000000001'),
  ('30000000-0000-0000-0000-000000000002', 'SCK7354', 'Volvo',         'FH 460',      28000.000, 9000.000, '20000000-0000-0000-0000-000000000001'),
  ('30000000-0000-0000-0000-000000000003', 'IAD2196', 'Mercedes-Benz', 'Actros 2646', 26000.000, 8800.000, '20000000-0000-0000-0000-000000000001')
on conflict do nothing;

-- Permisos. El de la empresa y los PNC/ITV de cada vehiculo, con su archivo.
-- El PNC de IAD2196 vencio hace 20 dias: la guia G3 circula sin el
insert into permisos (id, codigo_validacion, fecha_vencimiento, empresa_id) values
  ('62000000-0000-0000-0000-000000000001', 'TRC-7F3K-92QD', pg_temp.dia(400), '20000000-0000-0000-0000-000000000001')
on conflict do nothing;

insert into permisos_nacionales_circulacion (id, numero, fecha_vencimiento, vehiculo_id) values
  ('60000000-0000-0000-0000-000000000001', 'PNC-2026-018734', pg_temp.dia(290), '30000000-0000-0000-0000-000000000001'),
  ('60000000-0000-0000-0000-000000000002', 'PNC-2026-021457', pg_temp.dia(150), '30000000-0000-0000-0000-000000000002'),
  ('60000000-0000-0000-0000-000000000003', 'PNC-2025-009362', pg_temp.dia(-20), '30000000-0000-0000-0000-000000000003')
on conflict do nothing;

insert into inspecciones_tecnicas_vehiculares (id, fecha_vencimiento, vehiculo_id) values
  ('61000000-0000-0000-0000-000000000001', pg_temp.dia(200), '30000000-0000-0000-0000-000000000001'),
  ('61000000-0000-0000-0000-000000000002', pg_temp.dia(95),  '30000000-0000-0000-0000-000000000002'),
  ('61000000-0000-0000-0000-000000000003', pg_temp.dia(240), '30000000-0000-0000-0000-000000000003')
on conflict do nothing;

-- El contenido de cada archivo esta en infra/seed/archivos/<clave>.pdf
-- (seed.sh lo copia a ./archivos)
insert into archivos (id, clave, nombre, tipo_mime, tamano) values
  ('70000000-0000-0000-0000-000000000001', 'mib3fef0y83ccj6c9w7ds07n9mu3', 'PNC_SBN4821.pdf',         'application/pdf', 853),
  ('70000000-0000-0000-0000-000000000002', '399t46ewwl6brq5rt28oxd34n6jw', 'ITV_SBN4821.pdf',         'application/pdf', 804),
  ('70000000-0000-0000-0000-000000000003', 'c064oevu4y3n2o0u2f1ajxwxn2jt', 'PNC_SCK7354.pdf',         'application/pdf', 853),
  ('70000000-0000-0000-0000-000000000004', '071i32w0owhr1tlckzwxvhgkwpzm', 'ITV_SCK7354.pdf',         'application/pdf', 804),
  ('70000000-0000-0000-0000-000000000005', 'mb9w9twis902thywe7vrz99uf1rw', 'PNC_IAD2196.pdf',         'application/pdf', 855),
  ('70000000-0000-0000-0000-000000000006', 'n5bpl3k6c0hmoyt419evcp46duf9', 'ITV_IAD2196.pdf',         'application/pdf', 817),
  ('70000000-0000-0000-0000-000000000007', 'prnbolj336txeu83ibuurnpk3ey8', 'Permiso_Transportes_Rodo.pdf', 'application/pdf', 798)
on conflict do nothing;

insert into archivos_adjuntos (id, tipo_entidad, entidad_id, nombre, archivo_id, creado) values
  ('71000000-0000-0000-0000-000000000001', 'PermisoNacionalDeCirculacion', '60000000-0000-0000-0000-000000000001', 'archivo', '70000000-0000-0000-0000-000000000001', now()),
  ('71000000-0000-0000-0000-000000000002', 'InspeccionTecnicaVehicular',   '61000000-0000-0000-0000-000000000001', 'archivo', '70000000-0000-0000-0000-000000000002', now()),
  ('71000000-0000-0000-0000-000000000003', 'PermisoNacionalDeCirculacion', '60000000-0000-0000-0000-000000000002', 'archivo', '70000000-0000-0000-0000-000000000003', now()),
  ('71000000-0000-0000-0000-000000000004', 'InspeccionTecnicaVehicular',   '61000000-0000-0000-0000-000000000002', 'archivo', '70000000-0000-0000-0000-000000000004', now()),
  ('71000000-0000-0000-0000-000000000005', 'PermisoNacionalDeCirculacion', '60000000-0000-0000-0000-000000000003', 'archivo', '70000000-0000-0000-0000-000000000005', now()),
  ('71000000-0000-0000-0000-000000000006', 'InspeccionTecnicaVehicular',   '61000000-0000-0000-0000-000000000003', 'archivo', '70000000-0000-0000-0000-000000000006', now()),
  ('71000000-0000-0000-0000-000000000007', 'Permiso',                      '62000000-0000-0000-0000-000000000001', 'archivo', '70000000-0000-0000-0000-000000000007', now())
on conflict do nothing;

-- Guias. Origen y destino coinciden con el primer y el ultimo punto de
-- tracking de cada viaje (mongodb.js)
insert into guias (id, fecha, origen, destino, ubicacion_origen, ubicacion_destino, tipo_carga, rubro_cliente, peso_carga, estado, empresa_id, chofer_id, vehiculo_id, creado) values
  ('40000000-0000-0000-0000-000000000001', pg_temp.dia(-18), 'Montevideo', 'Paysandú',
   'SRID=4326;POINT(-56.2105 -34.8941)', 'SRID=4326;POINT(-58.0756 -32.3214)',
   'REFRIGERADA', 'ALIMENTOS',    18500.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000021', '30000000-0000-0000-0000-000000000001', pg_temp.ts(-21, '15:12')),
  ('40000000-0000-0000-0000-000000000002', pg_temp.dia(-12), 'Montevideo', 'Rivera',
   'SRID=4326;POINT(-56.1645 -34.8695)', 'SRID=4326;POINT(-55.5507 -30.9053)',
   'GENERAL',     'CONSTRUCCION', 24000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000022', '30000000-0000-0000-0000-000000000002', pg_temp.ts(-15, '10:47')),
  ('40000000-0000-0000-0000-000000000003', pg_temp.dia(-9),  'Salto',      'Montevideo',
   'SRID=4326;POINT(-57.9612 -31.3880)', 'SRID=4326;POINT(-56.2105 -34.8941)',
   'GRANEL',      'AGROPECUARIO', 21000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000023', '30000000-0000-0000-0000-000000000003', pg_temp.ts(-11, '17:30')),
  ('40000000-0000-0000-0000-000000000004', pg_temp.dia(-5),  'Montevideo', 'Colonia del Sacramento',
   'SRID=4326;POINT(-56.2105 -34.8941)', 'SRID=4326;POINT(-57.8400 -34.4626)',
   'GENERAL',     'ALIMENTOS',    15000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000024', '30000000-0000-0000-0000-000000000002', pg_temp.ts(-7, '09:05')),
  ('40000000-0000-0000-0000-000000000005', pg_temp.dia(2),   'Montevideo', 'Salto',
   'SRID=4326;POINT(-56.2105 -34.8941)', 'SRID=4326;POINT(-57.9612 -31.3880)',
   'GRANEL',      'AGROPECUARIO', 25000.000, 'PENDIENTE',  '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000021', '30000000-0000-0000-0000-000000000001', pg_temp.ts(-1, '11:20')),
  ('40000000-0000-0000-0000-000000000006', pg_temp.dia(5),   'Montevideo', 'Melo',
   'SRID=4326;POINT(-56.1645 -34.8695)', 'SRID=4326;POINT(-54.1837 -32.3703)',
   'PELIGROSA',   'COMBUSTIBLES', 20000.000, 'PENDIENTE',  '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000025', '30000000-0000-0000-0000-000000000002', pg_temp.ts(0, '08:40'))
on conflict do nothing;

-- Ruta esperada de cada guia (en la app sale de Google Routes API). Mismos
-- tramos que los recorridos de mongodb.js, salvo G4: la ruta esperada sigue
-- por Ruta 1 y el viaje se desvio por Tarariras (infraccion DESVIO_DE_RUTA).
-- La distancia es el largo del trazado y la duracion supone 70 km/h
insert into rutas_guia (guia_id, trazado, distancia_km, duracion_segundos, calculada)
select r.guia_id::uuid, r.trazado::geography,
       round((ST_Length(r.trazado::geography) / 1000)::numeric, 3),
       round(ST_Length(r.trazado::geography) / 1000 / 70 * 3600)::integer,
       g.creado
from (values
  -- G1: Montevideo -> Paysandu por Ruta 1 y Ruta 3
  ('40000000-0000-0000-0000-000000000001', 'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6977 -34.5832, -56.7134 -34.3375, -56.8994 -33.5165, -57.6343 -32.6917, -58.0756 -32.3214)'),
  -- G2: Montevideo -> Rivera por Ruta 5
  ('40000000-0000-0000-0000-000000000002', 'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.2215 -34.7262, -56.2840 -34.5228, -56.2150 -34.0956, -56.5236 -33.3806, -56.5143 -32.8167, -55.9842 -31.7113, -55.5507 -30.9053)'),
  -- G3: Salto -> Montevideo por Ruta 3
  ('40000000-0000-0000-0000-000000000003', 'SRID=4326;LINESTRING(-57.9612 -31.3880, -58.0756 -32.3214, -57.6343 -32.6917, -56.8994 -33.5165, -56.7134 -34.3375, -56.6977 -34.5832, -56.3509 -34.7902, -56.2105 -34.8941)'),
  -- G4: Montevideo -> Colonia por Ruta 1 (empalme con Ruta 22, Colonia
  -- Valdense, Rosario, Riachuelo)
  ('40000000-0000-0000-0000-000000000004', 'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6195 -34.6331, -57.0432 -34.4198, -57.2340 -34.3683, -57.2397 -34.3400, -57.3542 -34.3260, -57.7300 -34.4400, -57.8400 -34.4626)'),
  -- G5: Montevideo -> Salto por Ruta 3
  ('40000000-0000-0000-0000-000000000005', 'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6977 -34.5832, -56.7134 -34.3375, -56.8994 -33.5165, -57.6343 -32.6917, -58.0756 -32.3214, -57.9612 -31.3880)'),
  -- G6: Montevideo -> Melo por Ruta 8 (Pando, Minas, Jose Pedro Varela, Treinta y Tres)
  ('40000000-0000-0000-0000-000000000006', 'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.0566 -34.8250, -55.9586 -34.7172, -55.6000 -34.5800, -55.2386 -34.3759, -54.5378 -33.4544, -54.3870 -33.2333, -54.1837 -32.3703)')
) as r (guia_id, trazado)
join guias g on g.id = r.guia_id::uuid
on conflict do nothing;

-- Eventos de viaje de las guias finalizadas. Los inicios y fines delimitan
-- los puntos de tracking de cada viaje (mongodb.js). La ubicacion es la del
-- tracking a esa hora: el inicio y la carga en el origen de la guia, la
-- descarga y el fin en el destino, y los incidentes donde el vehiculo estaba
-- (G2 parado en Durazno, G4 en el empalme de Ruta 1 con Ruta 22)
insert into eventos_viaje (id, tipo_evento, timestamp, peso, descripcion, autogenerado, guia_id, ubicacion) values
  -- G1: Montevideo -> Paysandu
  ('41000000-0000-0000-0000-000000000011', 'INICIO',    pg_temp.ts(-18, '06:00'), null,      null,  null,  '40000000-0000-0000-0000-000000000001', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000012', 'CARGA',     pg_temp.ts(-18, '06:20'), 18500.000, null,  null,  '40000000-0000-0000-0000-000000000001', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000013', 'DESCARGA',  pg_temp.ts(-18, '12:10'), 18500.000, null,  null,  '40000000-0000-0000-0000-000000000001', 'SRID=4326;POINT(-58.0756 -32.3214)'),
  ('41000000-0000-0000-0000-000000000014', 'FIN',       pg_temp.ts(-18, '12:40'), null,      null,  false, '40000000-0000-0000-0000-000000000001', 'SRID=4326;POINT(-58.0756 -32.3214)'),
  -- G2: Montevideo -> Rivera, con una pinchadura cerca de Durazno
  ('41000000-0000-0000-0000-000000000021', 'INICIO',    pg_temp.ts(-12, '07:00'), null,      null,  null,  '40000000-0000-0000-0000-000000000002', 'SRID=4326;POINT(-56.1645 -34.8695)'),
  ('41000000-0000-0000-0000-000000000022', 'CARGA',     pg_temp.ts(-12, '07:25'), 24000.000, null,  null,  '40000000-0000-0000-0000-000000000002', 'SRID=4326;POINT(-56.1645 -34.8695)'),
  ('41000000-0000-0000-0000-000000000023', 'INCIDENTE', pg_temp.ts(-12, '10:40'), null,
   'Pinchadura de neumático trasero en Ruta 5 km 183, a la altura de Durazno. Se cambió la rueda y se retomó el viaje 35 minutos después.', null, '40000000-0000-0000-0000-000000000002', 'SRID=4326;POINT(-56.5236 -33.3806)'),
  ('41000000-0000-0000-0000-000000000024', 'DESCARGA',  pg_temp.ts(-12, '15:20'), 24000.000, null,  null,  '40000000-0000-0000-0000-000000000002', 'SRID=4326;POINT(-55.5507 -30.9053)'),
  ('41000000-0000-0000-0000-000000000025', 'FIN',       pg_temp.ts(-12, '15:50'), null,      null,  false, '40000000-0000-0000-0000-000000000002', 'SRID=4326;POINT(-55.5507 -30.9053)'),
  -- G3: Salto -> Montevideo, con IAD2196 (PNC vencido)
  ('41000000-0000-0000-0000-000000000031', 'INICIO',    pg_temp.ts(-9, '05:30'),  null,      null,  null,  '40000000-0000-0000-0000-000000000003', 'SRID=4326;POINT(-57.9612 -31.3880)'),
  ('41000000-0000-0000-0000-000000000032', 'CARGA',     pg_temp.ts(-9, '05:50'),  21000.000, null,  null,  '40000000-0000-0000-0000-000000000003', 'SRID=4326;POINT(-57.9612 -31.3880)'),
  ('41000000-0000-0000-0000-000000000033', 'DESCARGA',  pg_temp.ts(-9, '13:30'),  21000.000, null,  null,  '40000000-0000-0000-0000-000000000003', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000034', 'FIN',       pg_temp.ts(-9, '14:00'),  null,      null,  false, '40000000-0000-0000-0000-000000000003', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  -- G4: Montevideo -> Colonia, desviado por Ruta 22 y Ruta 50 (Tarariras)
  ('41000000-0000-0000-0000-000000000041', 'INICIO',    pg_temp.ts(-5, '08:00'),  null,      null,  null,  '40000000-0000-0000-0000-000000000004', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000042', 'CARGA',     pg_temp.ts(-5, '08:20'),  15000.000, null,  null,  '40000000-0000-0000-0000-000000000004', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000043', 'INCIDENTE', pg_temp.ts(-5, '10:05'),  null,
   'Ruta 1 cortada a la altura del km 145 por obras de repavimentación. Policía Caminera desvía el tránsito por Ruta 22 hacia Tarariras.', null, '40000000-0000-0000-0000-000000000004', 'SRID=4326;POINT(-57.2340 -34.3683)'),
  ('41000000-0000-0000-0000-000000000044', 'DESCARGA',  pg_temp.ts(-5, '11:45'),  15000.000, null,  null,  '40000000-0000-0000-0000-000000000004', 'SRID=4326;POINT(-57.8400 -34.4626)'),
  ('41000000-0000-0000-0000-000000000045', 'FIN',       pg_temp.ts(-5, '12:10'),  null,      null,  false, '40000000-0000-0000-0000-000000000004', 'SRID=4326;POINT(-57.8400 -34.4626)')
on conflict do nothing;

-- Infracciones de Transportes Rodo. Cada una con la pista de auditoria y el
-- aviso al encargado que habria dejado el ciclo de vida real (ver
-- InfraccionServicio). El plazo de descargo es de 5 dias (configuracion de
-- V11). La evidencia tiene el mismo formato que la que arma cada auditoria y
-- sale de los mismos recorridos que mongodb.js
insert into infracciones (id, tipo, estado, clave_hecho, evidencia, limite_descargo, version, empresa_id, vehiculo_id, creado, actualizado) values
  -- SBN4821 circulo hace 3 dias sin guia de Montevideo a Minas por Ruta 8:
  -- la detecto la auditoria de tracking de esa noche. Plazo de descargo
  -- abierto
  ('80000000-0000-0000-0000-000000000001', 'VIAJE_SIN_GUIA', 'NOTIFICADA',
   'VIAJE_SIN_GUIA:SBN4821:' || pg_temp.dia(-3),
   pg_temp.evidencia_viaje_sin_guia('SBN4821', -3,
     'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.0566 -34.8250, -55.9586 -34.7172, -55.6000 -34.5800, -55.2386 -34.3759)',
     '09:00', '11:30'),
   pg_temp.ts(3, '02:00'), 0,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001',
   pg_temp.ts(-2, '02:00'), pg_temp.ts(-2, '02:00')),
  -- G3 con el PNC de IAD2196 vencido (la ITV estaba vigente)
  ('80000000-0000-0000-0000-000000000002', 'VEHICULO_SIN_HABILITACION_VIGENTE', 'CONFIRMADA',
   'VEHICULO_SIN_HABILITACION_VIGENTE:40000000-0000-0000-0000-000000000003',
   pg_temp.evidencia_sin_habilitacion('IAD2196', -9, pg_temp.dia(-20), pg_temp.dia(240),
     pg_temp.posiciones_viaje('IAD2196', pg_temp.ts(-9, '05:30'),
       array[pg_temp.ts(-9, '05:50'), pg_temp.ts(-9, '13:30'), pg_temp.ts(-9, '14:00')],
       array['SRID=4326;POINT(-57.9612 -31.3880)',
             'SRID=4326;LINESTRING(-57.9612 -31.3880, -58.0756 -32.3214, -57.6343 -32.6917, -56.8994 -33.5165, -56.7134 -34.3375, -56.6977 -34.5832, -56.3509 -34.7902, -56.2105 -34.8941)',
             'SRID=4326;POINT(-56.2105 -34.8941)']::geometry[])),
   pg_temp.ts(-3, '02:00'), 2,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000003',
   pg_temp.ts(-8, '02:00'), pg_temp.ts(-2, '10:15')),
  -- G4 se aparto de la ruta por Tarariras: las posiciones entre el empalme
  -- con Ruta 22 y Colonia quedan fuera de la ruta esperada
  ('80000000-0000-0000-0000-000000000003', 'DESVIO_DE_RUTA', 'DESESTIMADA',
   'DESVIO_DE_RUTA:40000000-0000-0000-0000-000000000004',
   pg_temp.evidencia_desvio('40000000-0000-0000-0000-000000000004', 'SCK7354',
     pg_temp.ts(-5, '08:00'), pg_temp.ts(-5, '12:10'),
     pg_temp.posiciones_viaje('SCK7354', pg_temp.ts(-5, '08:00'),
       array[pg_temp.ts(-5, '08:20'), pg_temp.ts(-5, '10:05'), pg_temp.ts(-5, '11:45'), pg_temp.ts(-5, '12:10')],
       array['SRID=4326;POINT(-56.2105 -34.8941)',
             'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6195 -34.6331, -57.0432 -34.4198, -57.2340 -34.3683)',
             'SRID=4326;LINESTRING(-57.2340 -34.3683, -57.6195 -34.2768, -57.7520 -34.3960, -57.8400 -34.4626)',
             'SRID=4326;POINT(-57.8400 -34.4626)']::geometry[])),
   pg_temp.ts(0, '12:30'), 2,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000002',
   pg_temp.ts(-5, '12:30'), pg_temp.ts(-1, '11:00'))
on conflict do nothing;

insert into descargos (id, fecha, descripcion, infraccion_id) values
  ('81000000-0000-0000-0000-000000000002', pg_temp.dia(-6),
   'El permiso nacional de circulación de IAD2196 venció mientras estaba en trámite su renovación ante la DNT (expediente iniciado 10 días antes del vencimiento). Por la demora del organismo el vehículo siguió operando con la constancia de inicio de trámite, que adjuntamos. Solicitamos se considere que la empresa actuó de buena fe.',
   '80000000-0000-0000-0000-000000000002'),
  ('81000000-0000-0000-0000-000000000003', pg_temp.dia(-4),
   'El desvío se debió al corte total de Ruta 1 a la altura del km 145 por obras de repavimentación. La Policía Caminera desvió el tránsito por Ruta 22 y Ruta 50 vía Tarariras, como consta en el incidente registrado por el chofer durante el viaje. Adjuntamos el aviso de corte publicado por el MTOP para ese día.',
   '80000000-0000-0000-0000-000000000003')
on conflict do nothing;

insert into resoluciones (id, fecha, fundamento, infraccion_id) values
  ('82000000-0000-0000-0000-000000000002', pg_temp.dia(-2),
   'Se confirma la infracción. La constancia de inicio de trámite no habilita a circular: a la fecha del viaje el PNC de IAD2196 llevaba 11 días vencido y la normativa exige el permiso vigente. La demora en la renovación no exime a la empresa de no asignar el vehículo a viajes hasta contar con el nuevo permiso.',
   '80000000-0000-0000-0000-000000000002'),
  ('82000000-0000-0000-0000-000000000003', pg_temp.dia(-1),
   'Se desestima la infracción. Se verificó con la Policía Caminera que ese día Ruta 1 estuvo cortada entre los km 140 y 160 y que el desvío oficial era por Ruta 22 y Ruta 50. El recorrido registrado por el tracking coincide con ese desvío y el chofer lo informó como incidente durante el viaje.',
   '80000000-0000-0000-0000-000000000003')
on conflict do nothing;

insert into auditorias_infraccion (id, timestamp, accion, estado_anterior, estado_nuevo, infraccion_id, usuario_id) values
  ('83000000-0000-0000-0000-000000000011', pg_temp.ts(-2, '02:00'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000001', null),
  ('83000000-0000-0000-0000-000000000021', pg_temp.ts(-8, '02:00'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000002', null),
  ('83000000-0000-0000-0000-000000000022', pg_temp.ts(-6, '16:20'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO', '80000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000000023', pg_temp.ts(-2, '10:15'), 'CONFIRMACION', 'EN_DESCARGO', 'CONFIRMADA', '80000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000003'),
  ('83000000-0000-0000-0000-000000000031', pg_temp.ts(-5, '12:30'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000003', null),
  ('83000000-0000-0000-0000-000000000032', pg_temp.ts(-4, '09:40'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO', '80000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000000033', pg_temp.ts(-1, '11:00'), 'DESESTIMACION', 'EN_DESCARGO', 'DESESTIMADA', '80000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000004')
on conflict do nothing;

-- Avisos a los encargados de Transportes Rodo. Sebastian Martinez tiene el
-- del viaje sin guia sin leer y los otros dos ya leidos (presento los
-- descargos); Nicolas Estefan tiene los tres sin leer
insert into notificaciones (id, timestamp, leida, encargado_empresa_id, infraccion_id) values
  ('84000000-0000-0000-0000-000000000001', pg_temp.ts(-2, '02:00'), false, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000001'),
  ('84000000-0000-0000-0000-000000000002', pg_temp.ts(-8, '02:00'), true,  '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000002'),
  ('84000000-0000-0000-0000-000000000003', pg_temp.ts(-5, '12:30'), true,  '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000003'),
  ('84000000-0000-0000-0000-000000000004', pg_temp.ts(-2, '02:00'), false, '10000000-0000-0000-0000-000000000013', '80000000-0000-0000-0000-000000000001'),
  ('84000000-0000-0000-0000-000000000005', pg_temp.ts(-8, '02:00'), false, '10000000-0000-0000-0000-000000000013', '80000000-0000-0000-0000-000000000002'),
  ('84000000-0000-0000-0000-000000000006', pg_temp.ts(-5, '12:30'), false, '10000000-0000-0000-0000-000000000013', '80000000-0000-0000-0000-000000000003')
on conflict do nothing;

-- Infraccion recurrente de Transportes Rodo: cinco viajes sin guia
-- confirmados dentro del periodo de 365 dias (configuracion de V11). La
-- detecto InfraccionRecurrenteServicio unos segundos despues de que se
-- confirmara la quinta. El viaje sin guia de hace 3 dias es posterior y queda
-- libre para la proxima recurrente
insert into infracciones_recurrentes (id, tipo, fecha, empresa_id, creado, actualizado) values
  ('85000000-0000-0000-0000-000000000001', 'VIAJE_SIN_GUIA_RECURRENTE', pg_temp.ts(-12, '10:00:02'),
   '20000000-0000-0000-0000-000000000001', pg_temp.ts(-12, '10:00:02'), pg_temp.ts(-12, '10:00:02'))
on conflict do nothing;

-- Los cinco viajes sin guia (tracking en mongodb.js). Cada uno lo detecto la
-- auditoria de tracking de esa noche. La version cuenta la deteccion, el
-- descargo (si hubo), la resolucion y la asociacion a la recurrente, que es
-- tambien su ultima modificacion
insert into infracciones (id, tipo, estado, clave_hecho, evidencia, limite_descargo, version, empresa_id, vehiculo_id, infraccion_recurrente_id, creado, actualizado) values
  -- SCK7354 Montevideo -> Florida, sin descargo
  ('80000000-0000-0000-0000-000000000004', 'VIAJE_SIN_GUIA', 'CONFIRMADA',
   'VIAJE_SIN_GUIA:SCK7354:' || pg_temp.dia(-75),
   pg_temp.evidencia_viaje_sin_guia('SCK7354', -75,
     'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.2215 -34.7262, -56.2840 -34.5228, -56.2150 -34.0956)',
     '07:00', '09:00'),
   pg_temp.ts(-69, '02:00'), 2,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000002', '85000000-0000-0000-0000-000000000001',
   pg_temp.ts(-74, '02:00'), pg_temp.ts(-12, '10:00:02')),
  -- SBN4821 Montevideo -> San Jose de Mayo, con descargo
  ('80000000-0000-0000-0000-000000000005', 'VIAJE_SIN_GUIA', 'CONFIRMADA',
   'VIAJE_SIN_GUIA:SBN4821:' || pg_temp.dia(-61),
   pg_temp.evidencia_viaje_sin_guia('SBN4821', -61,
     'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6977 -34.5832, -56.7134 -34.3375)',
     '14:00', '15:30'),
   pg_temp.ts(-55, '02:00'), 3,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001', '85000000-0000-0000-0000-000000000001',
   pg_temp.ts(-60, '02:00'), pg_temp.ts(-12, '10:00:02')),
  -- IAD2196 Montevideo -> Canelones, sin descargo
  ('80000000-0000-0000-0000-000000000006', 'VIAJE_SIN_GUIA', 'CONFIRMADA',
   'VIAJE_SIN_GUIA:IAD2196:' || pg_temp.dia(-47),
   pg_temp.evidencia_viaje_sin_guia('IAD2196', -47,
     'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.2215 -34.7262, -56.2840 -34.5228)',
     '08:00', '09:10'),
   pg_temp.ts(-41, '02:00'), 2,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000003', '85000000-0000-0000-0000-000000000001',
   pg_temp.ts(-46, '02:00'), pg_temp.ts(-12, '10:00:02')),
  -- SCK7354 Montevideo -> Durazno, con descargo
  ('80000000-0000-0000-0000-000000000007', 'VIAJE_SIN_GUIA', 'CONFIRMADA',
   'VIAJE_SIN_GUIA:SCK7354:' || pg_temp.dia(-33),
   pg_temp.evidencia_viaje_sin_guia('SCK7354', -33,
     'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.2215 -34.7262, -56.2840 -34.5228, -56.2150 -34.0956, -56.5236 -33.3806)',
     '06:30', '09:30'),
   pg_temp.ts(-27, '02:00'), 3,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000002', '85000000-0000-0000-0000-000000000001',
   pg_temp.ts(-32, '02:00'), pg_temp.ts(-12, '10:00:02')),
  -- SBN4821 Montevideo -> Mercedes, con descargo. Su confirmacion disparo la
  -- recurrente
  ('80000000-0000-0000-0000-000000000008', 'VIAJE_SIN_GUIA', 'CONFIRMADA',
   'VIAJE_SIN_GUIA:SBN4821:' || pg_temp.dia(-20),
   pg_temp.evidencia_viaje_sin_guia('SBN4821', -20,
     'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6195 -34.6331, -57.3519 -34.3133, -57.3769 -33.8935, -58.0306 -33.2524)',
     '07:00', '11:00'),
   pg_temp.ts(-14, '02:00'), 3,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001', '85000000-0000-0000-0000-000000000001',
   pg_temp.ts(-19, '02:00'), pg_temp.ts(-12, '10:00:02'))
on conflict do nothing;

insert into descargos (id, fecha, descripcion, infraccion_id) values
  ('81000000-0000-0000-0000-000000000005', pg_temp.dia(-58),
   'El viaje a San José era un traslado de la unidad vacía al taller del concesionario para el service de los 300.000 km, no un transporte de carga. Adjuntamos la orden de trabajo del taller con fecha y hora de ingreso.',
   '80000000-0000-0000-0000-000000000005'),
  ('81000000-0000-0000-0000-000000000007', pg_temp.dia(-30),
   'La guía del viaje a Durazno se cargó en el sistema al día siguiente porque el encargado de logística estaba de licencia. La carga y el cliente son los mismos que figuran en la guía G-2026-0412, que adjuntamos.',
   '80000000-0000-0000-0000-000000000007'),
  ('81000000-0000-0000-0000-000000000008', pg_temp.dia(-17),
   'El chofer salió hacia Mercedes con la guía todavía en borrador por un error de comunicación con la oficina. Ya reforzamos el procedimiento interno: ningún vehículo sale sin la confirmación de la guía emitida.',
   '80000000-0000-0000-0000-000000000008')
on conflict do nothing;

insert into resoluciones (id, fecha, fundamento, infraccion_id) values
  ('82000000-0000-0000-0000-000000000004', pg_temp.dia(-68),
   'Se confirma la infracción. Venció el plazo de descargo sin que la empresa se presentara y el tracking registra 25 posiciones de SCK7354 entre Montevideo y Florida sin ninguna guía emitida para ese día.',
   '80000000-0000-0000-0000-000000000004'),
  ('82000000-0000-0000-0000-000000000005', pg_temp.dia(-54),
   'Se confirma la infracción. La orden de trabajo del taller tiene hora de ingreso 17:40, más de dos horas después de que la unidad llegara a San José, y la balanza de Ruta 1 registró carga en el eje trasero. No se acredita que el vehículo circulara vacío.',
   '80000000-0000-0000-0000-000000000005'),
  ('82000000-0000-0000-0000-000000000006', pg_temp.dia(-40),
   'Se confirma la infracción. Venció el plazo de descargo sin que la empresa se presentara y no existe guía para IAD2196 en la fecha del viaje.',
   '80000000-0000-0000-0000-000000000006'),
  ('82000000-0000-0000-0000-000000000007', pg_temp.dia(-26),
   'Se confirma la infracción. La guía debe estar emitida antes de iniciar el viaje: cargarla al día siguiente no regulariza el traslado. La guía G-2026-0412 adjunta corresponde además a otra fecha.',
   '80000000-0000-0000-0000-000000000007'),
  ('82000000-0000-0000-0000-000000000008', pg_temp.dia(-12),
   'Se confirma la infracción. Una guía en borrador no habilita a circular y la propia empresa reconoce que el vehículo salió sin la guía emitida. Se toma nota de las medidas internas adoptadas.',
   '80000000-0000-0000-0000-000000000008')
on conflict do nothing;

insert into auditorias_infraccion (id, timestamp, accion, estado_anterior, estado_nuevo, infraccion_id, usuario_id) values
  ('83000000-0000-0000-0000-000000000041', pg_temp.ts(-74, '02:00'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000004', null),
  ('83000000-0000-0000-0000-000000000042', pg_temp.ts(-68, '11:20'), 'CONFIRMACION', 'NOTIFICADA', 'CONFIRMADA', '80000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-000000000003'),
  ('83000000-0000-0000-0000-000000000051', pg_temp.ts(-60, '02:00'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000005', null),
  ('83000000-0000-0000-0000-000000000052', pg_temp.ts(-58, '15:05'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO', '80000000-0000-0000-0000-000000000005', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000000053', pg_temp.ts(-54, '09:50'), 'CONFIRMACION', 'EN_DESCARGO', 'CONFIRMADA', '80000000-0000-0000-0000-000000000005', '00000000-0000-0000-0000-000000000004'),
  ('83000000-0000-0000-0000-000000000061', pg_temp.ts(-46, '02:00'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000006', null),
  ('83000000-0000-0000-0000-000000000062', pg_temp.ts(-40, '14:30'), 'CONFIRMACION', 'NOTIFICADA', 'CONFIRMADA', '80000000-0000-0000-0000-000000000006', '00000000-0000-0000-0000-000000000003'),
  ('83000000-0000-0000-0000-000000000071', pg_temp.ts(-32, '02:00'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000007', null),
  ('83000000-0000-0000-0000-000000000072', pg_temp.ts(-30, '11:40'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO', '80000000-0000-0000-0000-000000000007', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000000073', pg_temp.ts(-26, '16:15'), 'CONFIRMACION', 'EN_DESCARGO', 'CONFIRMADA', '80000000-0000-0000-0000-000000000007', '00000000-0000-0000-0000-000000000004'),
  ('83000000-0000-0000-0000-000000000081', pg_temp.ts(-19, '02:00'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000008', null),
  ('83000000-0000-0000-0000-000000000082', pg_temp.ts(-17, '10:25'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO', '80000000-0000-0000-0000-000000000008', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000000083', pg_temp.ts(-12, '10:00'), 'CONFIRMACION', 'EN_DESCARGO', 'CONFIRMADA', '80000000-0000-0000-0000-000000000008', '00000000-0000-0000-0000-000000000003')
on conflict do nothing;

insert into auditorias_infraccion (id, timestamp, accion, infraccion_recurrente_id) values
  ('83000000-0000-0000-0000-000000000091', pg_temp.ts(-12, '10:00:02'), 'DETECCION_RECURRENTE',
   '85000000-0000-0000-0000-000000000001')
on conflict do nothing;

-- Avisos al encargado de los cinco viajes sin guia, ya leidos (la recurrente
-- no genera aviso)
insert into notificaciones (id, timestamp, leida, encargado_empresa_id, infraccion_id) values
  ('84000000-0000-0000-0000-000000000401', pg_temp.ts(-74, '02:00'), true, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000004'),
  ('84000000-0000-0000-0000-000000000501', pg_temp.ts(-60, '02:00'), true, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000005'),
  ('84000000-0000-0000-0000-000000000601', pg_temp.ts(-46, '02:00'), true, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000006'),
  ('84000000-0000-0000-0000-000000000701', pg_temp.ts(-32, '02:00'), true, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000007'),
  ('84000000-0000-0000-0000-000000000801', pg_temp.ts(-19, '02:00'), true, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000008')
on conflict do nothing;

-- Viajes de Transportes Rodo que dejaron infracciones de la auditoria de
-- eventos de viaje y de pesaje. Mismo esquema que G1 a G4: guia, ruta
-- esperada (sin desvios), eventos y tracking en mongodb.js. Los pesajes son
-- del Sistema de Balanzas (no se guardan aca, solo en la evidencia): peso
-- bruto, tara mas carga
insert into guias (id, fecha, origen, destino, ubicacion_origen, ubicacion_destino, tipo_carga, rubro_cliente, peso_carga, estado, empresa_id, chofer_id, vehiculo_id, creado) values
  ('40000000-0000-0000-0000-000000000007', pg_temp.dia(-4),  'Montevideo', 'Mercedes',
   'SRID=4326;POINT(-56.2105 -34.8941)', 'SRID=4326;POINT(-58.0306 -33.2524)',
   'GENERAL',     'ALIMENTOS',    22000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000022', '30000000-0000-0000-0000-000000000001', pg_temp.ts(-6, '14:10')),
  ('40000000-0000-0000-0000-000000000008', pg_temp.dia(-15), 'Montevideo', 'Durazno',
   'SRID=4326;POINT(-56.1645 -34.8695)', 'SRID=4326;POINT(-56.5236 -33.3806)',
   'GENERAL',     'CONSTRUCCION', 20000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000024', '30000000-0000-0000-0000-000000000002', pg_temp.ts(-17, '16:05')),
  ('40000000-0000-0000-0000-000000000009', pg_temp.dia(-25), 'Paysandú',   'Montevideo',
   'SRID=4326;POINT(-58.0756 -32.3214)', 'SRID=4326;POINT(-56.2105 -34.8941)',
   'GRANEL',      'AGROPECUARIO', 12000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000023', '30000000-0000-0000-0000-000000000003', pg_temp.ts(-27, '11:00'))
on conflict do nothing;

insert into rutas_guia (guia_id, trazado, distancia_km, duracion_segundos, calculada)
select r.guia_id::uuid, r.trazado::geography,
       round((ST_Length(r.trazado::geography) / 1000)::numeric, 3),
       round(ST_Length(r.trazado::geography) / 1000 / 70 * 3600)::integer,
       g.creado
from (values
  -- G7: Montevideo -> Mercedes por Ruta 1 y Ruta 2 (Libertad, Rosario, Cardona)
  ('40000000-0000-0000-0000-000000000007', 'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6195 -34.6331, -57.3519 -34.3133, -57.3769 -33.8935, -58.0306 -33.2524)'),
  -- G8: Montevideo -> Durazno por Ruta 5
  ('40000000-0000-0000-0000-000000000008', 'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.2215 -34.7262, -56.2840 -34.5228, -56.2150 -34.0956, -56.5236 -33.3806)'),
  -- G9: Paysandu -> Montevideo por Ruta 3 y Ruta 1
  ('40000000-0000-0000-0000-000000000009', 'SRID=4326;LINESTRING(-58.0756 -32.3214, -57.6343 -32.6917, -56.8994 -33.5165, -56.7134 -34.3375, -56.6977 -34.5832, -56.3509 -34.7902, -56.2105 -34.8941)')
) as r (guia_id, trazado)
join guias g on g.id = r.guia_id::uuid
on conflict do nothing;

insert into eventos_viaje (id, tipo_evento, timestamp, peso, descripcion, autogenerado, guia_id, ubicacion) values
  -- G7: carga los 22.000 kg de la guia en el puerto y 9.800 kg mas en
  -- Libertad: lleva 31.800 kg en un vehiculo de 30.000 kg de capacidad
  ('41000000-0000-0000-0000-000000000071', 'INICIO',    pg_temp.ts(-4, '07:00'),  null,      null,  null,  '40000000-0000-0000-0000-000000000007', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000072', 'CARGA',     pg_temp.ts(-4, '07:20'),  22000.000, null,  null,  '40000000-0000-0000-0000-000000000007', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000073', 'CARGA',     pg_temp.ts(-4, '08:35'),  9800.000,  null,  null,  '40000000-0000-0000-0000-000000000007', 'SRID=4326;POINT(-56.6195 -34.6331)'),
  ('41000000-0000-0000-0000-000000000074', 'DESCARGA',  pg_temp.ts(-4, '11:30'),  31800.000, null,  null,  '40000000-0000-0000-0000-000000000007', 'SRID=4326;POINT(-58.0306 -33.2524)'),
  ('41000000-0000-0000-0000-000000000075', 'FIN',       pg_temp.ts(-4, '12:00'),  null,      null,  false, '40000000-0000-0000-0000-000000000007', 'SRID=4326;POINT(-58.0306 -33.2524)'),
  -- G8: parado 40 minutos en Florida, donde bajo 6.000 kg sin registrar la
  -- descarga (las balanzas de Ruta 5 antes y despues de Florida lo muestran)
  ('41000000-0000-0000-0000-000000000081', 'INICIO',    pg_temp.ts(-15, '07:00'), null,      null,  null,  '40000000-0000-0000-0000-000000000008', 'SRID=4326;POINT(-56.1645 -34.8695)'),
  ('41000000-0000-0000-0000-000000000082', 'CARGA',     pg_temp.ts(-15, '07:25'), 20000.000, null,  null,  '40000000-0000-0000-0000-000000000008', 'SRID=4326;POINT(-56.1645 -34.8695)'),
  ('41000000-0000-0000-0000-000000000083', 'INCIDENTE', pg_temp.ts(-15, '09:10'), null,
   'Detención en estación de servicio de Florida para descanso del chofer y control de amarres de la carga.', null, '40000000-0000-0000-0000-000000000008', 'SRID=4326;POINT(-56.2150 -34.0956)'),
  ('41000000-0000-0000-0000-000000000084', 'DESCARGA',  pg_temp.ts(-15, '11:00'), 20000.000, null,  null,  '40000000-0000-0000-0000-000000000008', 'SRID=4326;POINT(-56.5236 -33.3806)'),
  ('41000000-0000-0000-0000-000000000085', 'FIN',       pg_temp.ts(-15, '11:30'), null,      null,  false, '40000000-0000-0000-0000-000000000008', 'SRID=4326;POINT(-56.5236 -33.3806)'),
  -- G9: carga 12.000 kg, descarga 5.000 en San Jose y registra 9.000 (en vez
  -- de 7.000) en Montevideo
  ('41000000-0000-0000-0000-000000000091', 'INICIO',    pg_temp.ts(-25, '05:30'), null,      null,  null,  '40000000-0000-0000-0000-000000000009', 'SRID=4326;POINT(-58.0756 -32.3214)'),
  ('41000000-0000-0000-0000-000000000092', 'CARGA',     pg_temp.ts(-25, '05:50'), 12000.000, null,  null,  '40000000-0000-0000-0000-000000000009', 'SRID=4326;POINT(-58.0756 -32.3214)'),
  ('41000000-0000-0000-0000-000000000093', 'DESCARGA',  pg_temp.ts(-25, '10:10'), 5000.000,  null,  null,  '40000000-0000-0000-0000-000000000009', 'SRID=4326;POINT(-56.7134 -34.3375)'),
  ('41000000-0000-0000-0000-000000000094', 'DESCARGA',  pg_temp.ts(-25, '11:50'), 9000.000,  null,  null,  '40000000-0000-0000-0000-000000000009', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000095', 'FIN',       pg_temp.ts(-25, '12:20'), null,      null,  false, '40000000-0000-0000-0000-000000000009', 'SRID=4326;POINT(-56.2105 -34.8941)')
on conflict do nothing;

-- La auditoria de pesaje corre cada pocos minutos y la de eventos al
-- registrarse el fin del viaje. Encargados avisados: los dos desde que se
-- sumo Nicolas Estefan (ver los de G3 y G4), antes solo Sebastian Martinez
insert into infracciones (id, tipo, estado, clave_hecho, evidencia, limite_descargo, version, empresa_id, vehiculo_id, creado, actualizado) values
  -- G7 paso por la balanza de Ruta 1 (peaje Cufre) con 41.340 kg brutos:
  -- 9.500 de tara mas la carga. Plazo abierto, ya presento el descargo
  ('80000000-0000-0000-0000-000000000009', 'EXCESO_DE_CARGA_EXPLICITO', 'EN_DESCARGO',
   'EXCESO_DE_CARGA_EXPLICITO:SBN4821:' || pg_temp.dia(-4),
   pg_temp.evidencia_exceso_explicito('SBN4821', pg_temp.ts(-4, '09:25'), 41340),
   pg_temp.ts(1, '09:40'), 1,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001',
   pg_temp.ts(-4, '09:40'), pg_temp.ts(-2, '15:30')),
  -- G7 segun sus propios eventos: 31.800 kg despues de la carga en Libertad
  ('80000000-0000-0000-0000-000000000010', 'EXCESO_DE_CARGA_IMPLICITO', 'NOTIFICADA',
   'EXCESO_DE_CARGA_IMPLICITO:40000000-0000-0000-0000-000000000007',
   pg_temp.evidencia_exceso_implicito('40000000-0000-0000-0000-000000000007',
     array['41000000-0000-0000-0000-000000000072', '41000000-0000-0000-0000-000000000073']::uuid[]),
   pg_temp.ts(1, '12:00:05'), 0,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001',
   pg_temp.ts(-4, '12:00:05'), pg_temp.ts(-4, '12:00:05')),
  -- G8: 29.020 kg en la balanza de Canelones y 23.010 en la de Sarandi
  -- Grande, sin una descarga entre medio (solo la detencion en Florida)
  ('80000000-0000-0000-0000-000000000011', 'EVENTO_NO_NOTIFICADO', 'CONFIRMADA',
   'EVENTO_NO_NOTIFICADO:40000000-0000-0000-0000-000000000008',
   pg_temp.evidencia_evento_no_notificado('40000000-0000-0000-0000-000000000008',
     pg_temp.ts(-15, '08:20'), 29020, pg_temp.ts(-15, '10:20'), 23010),
   pg_temp.ts(-10, '11:30:08'), 1,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000002',
   pg_temp.ts(-15, '11:30:08'), pg_temp.ts(-9, '10:45')),
  -- G9: la descarga de 9.000 kg en Montevideo supera los 7.000 que quedaban
  ('80000000-0000-0000-0000-000000000012', 'SECUENCIA_DE_EVENTOS_IMPOSIBLE', 'DESESTIMADA',
   'SECUENCIA_DE_EVENTOS_IMPOSIBLE:40000000-0000-0000-0000-000000000009',
   pg_temp.evidencia_secuencia_imposible('40000000-0000-0000-0000-000000000009',
     array['41000000-0000-0000-0000-000000000092', '41000000-0000-0000-0000-000000000093', '41000000-0000-0000-0000-000000000094']::uuid[]),
   pg_temp.ts(-20, '12:20:06'), 2,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000003',
   pg_temp.ts(-25, '12:20:06'), pg_temp.ts(-19, '15:10'))
on conflict do nothing;

insert into descargos (id, fecha, descripcion, infraccion_id) values
  ('81000000-0000-0000-0000-000000000009', pg_temp.dia(-2),
   'Cuestionamos la medición de la balanza del peaje Cufré: el ticket de la balanza del cliente en Mercedes, calibrada por el LATU en setiembre, registró 39.380 kg brutos para la misma unidad dos horas después, por debajo del máximo permitido. Adjuntamos el ticket y el certificado de calibración.',
   '80000000-0000-0000-0000-000000000009'),
  ('81000000-0000-0000-0000-000000000012', pg_temp.dia(-23),
   'La descarga en Montevideo fue de 7.000 kg, no de 9.000: el chofer cometió un error al ingresar el peso en la aplicación. Adjuntamos el remito firmado por el cliente en el puerto, que indica 7.000 kg de soja, y el ticket de la balanza de la terminal.',
   '80000000-0000-0000-0000-000000000012')
on conflict do nothing;

insert into resoluciones (id, fecha, fundamento, infraccion_id) values
  ('82000000-0000-0000-0000-000000000011', pg_temp.dia(-9),
   'Se confirma la infracción. Venció el plazo de descargo sin que la empresa se presentara. Entre las balanzas de Ruta 5 en Canelones y Sarandí Grande el peso bruto de SCK7354 bajó 6.010 kg y el único evento registrado en ese tramo es una detención en Florida, sin ninguna descarga notificada.',
   '80000000-0000-0000-0000-000000000011'),
  ('82000000-0000-0000-0000-000000000012', pg_temp.dia(-19),
   'Se desestima la infracción. El remito firmado por el cliente y el ticket de la balanza de la terminal acreditan una descarga de 7.000 kg en Montevideo, que coincide con lo que quedaba a bordo. La inconsistencia se debe a un error de tipeo del chofer y no a un movimiento de carga no declarado.',
   '80000000-0000-0000-0000-000000000012')
on conflict do nothing;

insert into auditorias_infraccion (id, timestamp, accion, estado_anterior, estado_nuevo, infraccion_id, usuario_id) values
  ('83000000-0000-0000-0000-000000000901', pg_temp.ts(-4, '09:40'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000009', null),
  ('83000000-0000-0000-0000-000000000902', pg_temp.ts(-2, '15:30'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO', '80000000-0000-0000-0000-000000000009', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000001001', pg_temp.ts(-4, '12:00:05'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000010', null),
  ('83000000-0000-0000-0000-000000001101', pg_temp.ts(-15, '11:30:08'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000011', null),
  ('83000000-0000-0000-0000-000000001102', pg_temp.ts(-9, '10:45'), 'CONFIRMACION', 'NOTIFICADA', 'CONFIRMADA', '80000000-0000-0000-0000-000000000011', '00000000-0000-0000-0000-000000000003'),
  ('83000000-0000-0000-0000-000000001201', pg_temp.ts(-25, '12:20:06'), 'DETECCION', null, 'NOTIFICADA', '80000000-0000-0000-0000-000000000012', null),
  ('83000000-0000-0000-0000-000000001202', pg_temp.ts(-23, '17:05'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO', '80000000-0000-0000-0000-000000000012', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000001203', pg_temp.ts(-19, '15:10'), 'DESESTIMACION', 'EN_DESCARGO', 'DESESTIMADA', '80000000-0000-0000-0000-000000000012', '00000000-0000-0000-0000-000000000004')
on conflict do nothing;

-- Sebastian Martinez leyo el del exceso explicito (presento el descargo) y
-- los viejos; el del exceso implicito esta sin leer para los dos
insert into notificaciones (id, timestamp, leida, encargado_empresa_id, infraccion_id) values
  ('84000000-0000-0000-0000-000000000901', pg_temp.ts(-4, '09:40'),     true,  '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000009'),
  ('84000000-0000-0000-0000-000000000902', pg_temp.ts(-4, '09:40'),     false, '10000000-0000-0000-0000-000000000013', '80000000-0000-0000-0000-000000000009'),
  ('84000000-0000-0000-0000-000000001001', pg_temp.ts(-4, '12:00:05'),  false, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000010'),
  ('84000000-0000-0000-0000-000000001002', pg_temp.ts(-4, '12:00:05'),  false, '10000000-0000-0000-0000-000000000013', '80000000-0000-0000-0000-000000000010'),
  ('84000000-0000-0000-0000-000000001101', pg_temp.ts(-15, '11:30:08'), true,  '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000011'),
  ('84000000-0000-0000-0000-000000001201', pg_temp.ts(-25, '12:20:06'), true,  '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000012')
on conflict do nothing;

-- Autor del descargo y de la resolucion: el usuario de su registro de auditoria
update descargos d
set autor_id = a.usuario_id
from auditorias_infraccion a
where a.infraccion_id = d.infraccion_id
  and a.accion = 'PRESENTACION_DESCARGO'
  and d.autor_id is null;

update resoluciones r
set autor_id = a.usuario_id
from auditorias_infraccion a
where a.infraccion_id = r.infraccion_id
  and a.accion in ('CONFIRMACION', 'DESESTIMACION')
  and r.autor_id is null;

-- Nodo de tracking desplegado en Northflank (sistema-tracking).
insert into nodos_perifericos (id, tipo, nombre, url_api, estado, creado, actualizado) values
  ('85000000-0000-0000-0000-000000000001', 'TRACKING', 'tracking-norte',
   'https://p01--sistema-tracking--xcqgswkxdrlg.code.run', 'DESCONOCIDO', now(), now())
on conflict do nothing;

-- Nodo de balanzas local (sistema-balanzas con PORT=3200, ver su README).
-- Reemplaza a la variable BALANZAS_URL: los nodos de balanzas se registran
-- aca (pagina de nodos perifericos) y puede haber varios
insert into nodos_perifericos (id, tipo, nombre, url_api, estado, creado, actualizado) values
  ('85000000-0000-0000-0000-000000000002', 'BALANZAS', 'balanzas-local',
   'http://host.docker.internal:3200', 'DESCONOCIDO', now(), now())
on conflict do nothing;

-- ---------------------------------------------------------------------------
-- Volumen para la informacion publica, el backoffice y el dashboard (ver el
-- encabezado). Todo lo de aca sale de md5 de claves fijas, asi que se puede
-- volver a correr sin duplicar.
-- ---------------------------------------------------------------------------


-- Entero pseudoaleatorio pero fijo (0 a 2^28) a partir de un texto
create function pg_temp.h(t text) returns integer
language sql immutable as $$
    select ('x' || substr(md5(t), 1, 7))::bit(28)::integer
$$;

-- Dia de hoy en Montevideo
create function pg_temp.hoy() returns date
language sql stable as $$
    select (now() at time zone 'America/Montevideo')::date
$$;

-- Instante de ese dia a esa cantidad de minutos de la medianoche, hora de Montevideo
create function pg_temp.ts_dia(d date, minutos integer) returns timestamptz
language sql stable as $$
    select (d + make_interval(mins => minutos)) at time zone 'America/Montevideo'
$$;

-- Cedula con su digito verificador (base de 7 digitos)
create function pg_temp.ci(base integer) returns text
language sql immutable as $$
    select base::text || ((10 - sum(substr(base::text, i, 1)::integer * (array[2, 9, 8, 7, 6, 3, 4])[i]) % 10) % 10)::text
    from generate_series(1, 7) as i
$$;

create temp table pub_ciudades (nombre text primary key, depto char(1), lon float8, lat float8) on commit drop;
insert into pub_ciudades values
  ('Montevideo',             'S', -56.1645, -34.9011),
  ('Canelones',              'A', -56.2847, -34.5228),
  ('Las Piedras',            'A', -56.2196, -34.7302),
  ('Pando',                  'A', -55.9584, -34.7172),
  ('Santa Lucía',            'A', -56.3906, -34.4532),
  ('Progreso',               'A', -56.2192, -34.6658),
  ('Atlántida',              'A', -55.7614, -34.7719),
  ('San José de Mayo',       'M', -56.7136, -34.3375),
  ('Colonia del Sacramento', 'L', -57.8445, -34.4626),
  ('Carmelo',                'L', -58.2858, -34.0003),
  ('Nueva Palmira',          'L', -58.4171, -33.8703),
  ('Mercedes',               'K', -58.0306, -33.2524),
  ('Dolores',                'K', -58.2152, -33.5307),
  ('Fray Bentos',            'J', -58.3036, -33.1165),
  ('Young',                  'J', -57.6328, -32.6953),
  ('San Javier',             'J', -58.1333, -32.6667),
  ('Paysandú',               'I', -58.0756, -32.3214),
  ('Guichón',                'I', -57.1997, -32.3525),
  ('Salto',                  'H', -57.9606, -31.3833),
  ('Artigas',                'G', -56.4675, -30.4000),
  ('Rivera',                 'F', -55.5508, -30.9053),
  ('Tranqueras',             'F', -55.7536, -31.1964),
  ('Tacuarembó',             'R', -55.9800, -31.7110),
  ('Tambores',               'R', -56.2560, -31.8740),
  ('Paso de los Toros',      'R', -56.5230, -32.8170),
  ('Durazno',                'Q', -56.5236, -33.3806),
  ('Florida',                'O', -56.2150, -34.0956),
  ('Trinidad',               'N', -56.9010, -33.5165),
  ('Minas',                  'P', -55.2377, -34.3759),
  ('José Pedro Varela',      'P', -54.5333, -33.4544),
  ('Maldonado',              'B', -54.9500, -34.9000),
  ('Pan de Azúcar',          'B', -55.2353, -34.7787),
  ('Rocha',                  'C', -54.3333, -34.4833),
  ('Lascano',                'C', -54.2167, -33.6722),
  ('Treinta y Tres',         'D', -54.3833, -33.2333),
  ('Cerro Chato',            'D', -55.1333, -33.1000),
  ('Melo',                   'E', -54.1833, -32.3667);

-- Modelos de camion: capacidad de carga entre cap_min y cap_max, tara aproximada (kg)
create temp table pub_modelos (id integer primary key, marca text, modelo text, cap_min integer, cap_max integer, tara integer) on commit drop;
insert into pub_modelos values
  ( 1, 'Volvo',         'FH 460',               28000, 30000, 15200),
  ( 2, 'Scania',        'R 450',                28000, 30000, 15000),
  ( 3, 'Mercedes-Benz', 'Actros 2646',          27000, 30000, 15400),
  ( 4, 'Iveco',         'S-Way 480',            27000, 29500, 15100),
  ( 5, 'DAF',           'XF 480',               28000, 30000, 14900),
  ( 6, 'Sinotruk',      'Sitrak C7H',           26000, 28500, 15800),
  ( 7, 'Mercedes-Benz', 'Atego 1726',            9000, 11000,  7200),
  ( 8, 'Iveco',         'Tector 170E28',         9000, 10500,  7000),
  ( 9, 'Volkswagen',    'Constellation 17.280',  9500, 11500,  7400),
  (10, 'Ford',          'Cargo 1723',            8500, 10000,  6900),
  (11, 'Volkswagen',    'Delivery 11.180',       4500,  6000,  3900),
  (12, 'JAC',           'N120',                  4000,  5000,  3500),
  (13, 'Volvo',         'FMX 460',              18000, 22000, 11800),
  (14, 'Scania',        'G 410 XT',             18000, 21000, 11500),
  (15, 'Sinotruk',      'Howo 6x4',             17000, 20000, 12200),
  (16, 'Mercedes-Benz', 'Axor 3344',            18000, 21000, 11900),
  (17, 'Scania',        'R 450 Cisterna',       25000, 28000, 15800),
  (18, 'Volvo',         'FH 460 Cisterna',      25000, 28000, 16000),
  (19, 'Mercedes-Benz', 'Actros 2651',          25000, 28000, 15900),
  (20, 'Volvo',         'FH 540',               29000, 32000, 16500),
  (21, 'Scania',        'R 540',                29000, 32000, 16300);

-- Como trabaja cada rubro. Los arrays con valores repetidos son pesos.
-- viajes_mes: viajes por vehiculo en un mes normal; estacional: factor de
-- enero a diciembre; local_pct: porcentaje de viajes que salen de la ciudad
-- de la empresa (el resto, de alguno de los origenes)
create temp table pub_rubros (
  rubro text primary key,
  viajes_mes numeric,
  estacional numeric[],
  local_pct integer,
  origenes text[],
  destinos text[],
  tipos text[],
  modelos integer[]
) on commit drop;
insert into pub_rubros values
  ('AGROPECUARIO', 4.5,
   '{0.75,0.70,1.00,1.45,1.55,1.25,0.90,0.80,0.80,0.90,1.15,1.30}', 55,
   '{Young,Mercedes,Dolores,Paysandú,"Treinta y Tres",Durazno,Trinidad,Lascano}',
   '{"Nueva Palmira","Nueva Palmira",Montevideo,Montevideo,Paysandú,"Treinta y Tres",Mercedes,Salto}',
   '{GRANEL,GRANEL,GRANEL,GRANEL,GRANEL,GRANEL,GRANEL,GENERAL,GENERAL,REFRIGERADA}',
   '{1,1,2,2,3,4,5,6,6,9,13,14}'),
  ('ALIMENTOS', 8,
   '{1.10,0.95,1.00,0.95,0.95,0.95,1.00,0.95,0.95,1.00,1.05,1.30}', 55,
   '{Montevideo,Montevideo,Florida,"San José de Mayo",Canelones,"Las Piedras",Progreso}',
   '{Montevideo,Maldonado,Salto,Paysandú,Rivera,"Colonia del Sacramento",Durazno,Florida,Tacuarembó,Minas,Rocha,Melo}',
   '{REFRIGERADA,REFRIGERADA,REFRIGERADA,REFRIGERADA,REFRIGERADA,REFRIGERADA,GENERAL,GENERAL,GENERAL,GENERAL}',
   '{7,7,8,9,10,11,11,12,1,3}'),
  ('COMBUSTIBLES', 7,
   '{1.15,1.05,1.00,1.10,1.10,0.95,0.95,0.90,0.90,0.95,1.00,1.10}', 10,
   '{Montevideo,Montevideo,Montevideo,Montevideo,Paysandú}',
   '{Durazno,Florida,Minas,Maldonado,Rocha,"Treinta y Tres",Melo,Tacuarembó,Rivera,Salto,Artigas,Mercedes,"Colonia del Sacramento","San José de Mayo",Canelones,Young}',
   '{PELIGROSA,PELIGROSA,PELIGROSA,PELIGROSA,PELIGROSA,PELIGROSA,PELIGROSA,PELIGROSA,PELIGROSA,GENERAL}',
   '{17,17,18,19,19,9}'),
  ('CONSTRUCCION', 8,
   '{0.45,0.90,1.05,1.05,1.00,0.95,0.85,0.95,1.05,1.10,1.10,0.90}', 60,
   '{"Santa Lucía","San José de Mayo",Minas,"Pan de Azúcar",Carmelo,Florida}',
   '{Montevideo,Montevideo,Montevideo,Maldonado,Canelones,Atlántida,Pando,"Colonia del Sacramento","Las Piedras","San José de Mayo"}',
   '{GRANEL,GRANEL,GRANEL,GRANEL,GRANEL,GRANEL,GENERAL,GENERAL,GENERAL,GENERAL}',
   '{13,14,15,15,16,1,9,10}'),
  ('FORESTAL', 7,
   '{1.00,1.00,1.05,1.05,1.00,0.90,0.85,0.85,0.95,1.05,1.05,0.95}', 60,
   '{Tacuarembó,Tambores,Rivera,Tranqueras,Guichón,"Paso de los Toros","José Pedro Varela",Young}',
   '{"Fray Bentos","Fray Bentos","Paso de los Toros","Paso de los Toros",Montevideo,Rivera,Tacuarembó}',
   '{GENERAL,GENERAL,GENERAL,GENERAL,GENERAL,GENERAL,GENERAL,GRANEL,GRANEL,GRANEL}',
   '{20,21,20,1,2,6}'),
  ('OTRO', 5,
   '{0.85,0.90,1.00,1.00,1.00,0.95,0.95,1.00,1.00,1.05,1.10,1.25}', 55,
   '{Montevideo,Montevideo,Montevideo,Montevideo,Salto,Rivera,"Colonia del Sacramento"}',
   '{Montevideo,Rivera,Salto,Artigas,Paysandú,"Colonia del Sacramento",Rocha,Maldonado,Melo,Durazno,Tacuarembó,Mercedes}',
   '{GENERAL,GENERAL,GENERAL,GENERAL,GENERAL,GENERAL,GENERAL,PELIGROSA,REFRIGERADA,GRANEL}',
   '{1,2,3,5,7,8,9,10,11,12}');

-- alta: meses que lleva operando; baja: dias desde que se dio de baja;
-- permiso: V vigente, X vencido, null sin permiso; perfil: 0 cumplidora a 3
-- reincidente
create temp table pub_empresas (
  n integer primary key,
  nombre text,
  sociedad text,
  direccion text,
  ciudad text references pub_ciudades,
  rubro text references pub_rubros,
  flota integer,
  alta integer,
  baja integer,
  permiso char(1),
  perfil integer
) on commit drop;
insert into pub_empresas values
  ( 1, 'Agrotransportes del Litoral',      'S.A.',   'Ruta 3 km 372',                 'Paysandú',               'AGROPECUARIO', 14, 60, null, 'V', 1),
  ( 2, 'Fletes La Cosecha',                'S.R.L.', 'Av. 18 de Julio 1240',          'Young',                  'AGROPECUARIO',  6, 60, null, 'V', 2),
  ( 3, 'Transportes Queguay',              'S.A.',   'Bv. Artigas 1895',              'Paysandú',               'AGROPECUARIO',  9, 60, null, 'V', 1),
  ( 4, 'Logística Granos del Este',        'S.A.',   'Ruta 8 km 286',                 'Treinta y Tres',         'AGROPECUARIO', 11, 60, null, 'V', 0),
  ( 5, 'Transportes Hnos. Bentancor',      'S.R.L.', 'Giménez 512',                   'Mercedes',               'AGROPECUARIO',  4, 60, null, 'V', 3),
  ( 6, 'Cargas Río Negro',                 'Ltda.',  'Ruta 3 km 304',                 'Young',                  'AGROPECUARIO',  3, 60, null, 'X', 2),
  ( 7, 'Transportes San Javier',           'S.R.L.', 'Calle Principal 214',           'San Javier',             'AGROPECUARIO',  2, 60, null, 'V', 1),
  ( 8, 'Agrofletes Durazno',               'S.A.',   'Ruta 5 km 183',                 'Durazno',                'AGROPECUARIO',  7, 60, null, 'V', 1),
  ( 9, 'Transportes Arroceros del Este',   'S.A.',   'Ruta 14 km 469',                'Lascano',                'AGROPECUARIO', 12, 60, null, 'V', 0),
  (10, 'Fletes del Yí',                    'S.R.L.', 'Av. Churchill 1033',            'Durazno',                'AGROPECUARIO',  3, 60, null, null, 2),
  (11, 'Transportes Dolores',              'S.R.L.', 'Ruta 21 km 315',                'Dolores',                'AGROPECUARIO',  5, 60, null, 'V', 1),
  (12, 'Cargas Ganaderas Tacuarembó',      'S.A.',   'Ruta 5 km 388',                 'Tacuarembó',             'AGROPECUARIO',  4,  8, null, 'V', 1),
  (13, 'Transportes Cerro Chato',          'Ltda.',  'Ruta 7 km 278',                 'Cerro Chato',            'AGROPECUARIO',  2, 60, null, 'X', 3),
  (14, 'Frigotransporte Oriental',         'S.A.',   'Camino Lecocq 1680',            'Montevideo',             'ALIMENTOS',    18, 60, null, 'V', 1),
  (15, 'Distribuidora Frío Sur',           'S.A.',   'Ruta 5 km 32',                  'Canelones',              'ALIMENTOS',    12, 60, null, 'V', 1),
  (16, 'Lácteos en Ruta',                  'S.R.L.', 'Ruta 5 km 98',                  'Florida',                'ALIMENTOS',     9, 60, null, 'V', 0),
  (17, 'Transportes Santa Lucía',          'S.R.L.', 'Rivera 455',                    'Santa Lucía',            'ALIMENTOS',     5, 60, null, 'V', 2),
  (18, 'Logística La Paz',                 'S.A.',   'Av. César Mayo Gutiérrez 2380', 'Las Piedras',            'ALIMENTOS',     8, 60, null, 'V', 1),
  (19, 'Refrigerados Colonia',             'S.R.L.', 'Ruta 1 km 175',                 'Colonia del Sacramento', 'ALIMENTOS',     4, 60, null, 'V', 1),
  (20, 'Transportes El Tambo',             'Ltda.',  'Ruta 3 km 92',                  'San José de Mayo',       'ALIMENTOS',     6, 60, null, 'V', 2),
  (21, 'Frío Norte Logística',             'S.A.',   'Av. Batlle y Ordóñez 3110',     'Salto',                  'ALIMENTOS',     7,  5, null, 'V', 1),
  (22, 'Distribuciones Canarias',          'S.R.L.', 'Treinta y Tres 520',            'Canelones',              'ALIMENTOS',     3, 60, null, null, 3),
  (23, 'Transporte Avícola Progreso',      'S.A.',   'Ruta 5 km 26',                  'Progreso',               'ALIMENTOS',     5, 60, null, 'V', 1),
  (24, 'Cargas Frescas del Este',          'S.R.L.', 'Av. Aiguá 2250',                'Maldonado',              'ALIMENTOS',     4, 60, null, 'X', 2),
  (25, 'Cisternas del Plata',              'S.A.',   'Carlos María Ramírez 1520',     'Montevideo',             'COMBUSTIBLES', 16, 60, null, 'V', 0),
  (26, 'Transportes La Teja',              'S.A.',   'Av. Agraciada 4210',            'Montevideo',             'COMBUSTIBLES', 10, 60, null, 'V', 1),
  (27, 'Combustibles en Ruta',             'S.R.L.', 'Ruta 3 km 365',                 'Paysandú',               'COMBUSTIBLES',  6, 60, null, 'V', 1),
  (28, 'Gas y Carga Uruguay',              'S.A.',   'Camino Tomkinson 2945',         'Montevideo',             'COMBUSTIBLES',  7, 60, null, 'V', 2),
  (29, 'Transportes Petroleros del Norte', 'S.A.',   'Ruta 5 km 497',                 'Rivera',                 'COMBUSTIBLES',  4, 60, null, 'V', 1),
  (30, 'Cisternas Minuano',                'S.R.L.', 'Ruta 5 km 186',                 'Durazno',                'COMBUSTIBLES',  3, 60, null, 'X', 2),
  (31, 'Transporte Energético del Sur',    'S.A.',   'Ruta 8 km 31',                  'Pando',                  'COMBUSTIBLES',  5,  3, null, 'V', 1),
  (32, 'Áridos del Santa Lucía',           'S.A.',   'Ruta 11 km 82',                 'San José de Mayo',       'CONSTRUCCION', 13, 60, null, 'V', 2),
  (33, 'Transportes Piedra Alta',          'S.R.L.', 'Ruta 5 km 96',                  'Florida',                'CONSTRUCCION',  6, 60, null, 'V', 1),
  (34, 'Hormigones y Fletes Minas',        'S.A.',   'Ruta 8 km 121',                 'Minas',                  'CONSTRUCCION',  9, 60, null, 'V', 1),
  (35, 'Volquetas Costa de Oro',           'S.R.L.', 'Ruta Interbalnearia km 45',     'Atlántida',              'CONSTRUCCION',  5, 60, null, 'V', 3),
  (36, 'Fletes Pan de Azúcar',             'Ltda.',  'Ruta 9 km 116',                 'Pan de Azúcar',          'CONSTRUCCION',  4, 60, null, 'V', 1),
  (37, 'Transportes Arenera Carmelo',      'S.R.L.', 'Ruta 21 km 251',                'Carmelo',                'CONSTRUCCION',  5, 60, null, 'V', 2),
  (38, 'Canteras y Cargas del Sur',        'S.A.',   'Camino Maldonado 7150',         'Montevideo',             'CONSTRUCCION', 11, 60, null, 'V', 1),
  (39, 'Transportes Áridos del Este',      'S.R.L.', 'Ruta 8 km 391',                 'Melo',                   'CONSTRUCCION',  3, 60, null, 'X', 2),
  (40, 'Logística Obra Plus',              'S.A.',   'Av. Millán 4620',               'Montevideo',             'CONSTRUCCION',  4, 60,  150, 'V', 3),
  (41, 'Fletes Cal y Portland',            'S.R.L.', 'Ruta 8 km 125',                 'Minas',                  'CONSTRUCCION',  6, 60, null, 'V', 1),
  (42, 'Forestal Transportes Tambores',    'S.A.',   'Ruta 26 km 211',                'Tambores',               'FORESTAL',     15, 60, null, 'V', 1),
  (43, 'Rolos del Norte',                  'S.A.',   'Ruta 5 km 488',                 'Rivera',                 'FORESTAL',     12, 60, null, 'V', 2),
  (44, 'Transportes Eucaliptus',           'S.R.L.', 'Ruta 5 km 251',                 'Paso de los Toros',      'FORESTAL',     10, 60, null, 'V', 0),
  (45, 'Fletes Madereros Rivera',          'S.R.L.', 'Av. Brasil 1320',               'Rivera',                 'FORESTAL',      5, 60, null, 'V', 1),
  (46, 'Cargas Forestales Guichón',        'Ltda.',  'Ruta 90 km 92',                 'Guichón',                'FORESTAL',      4, 60, null, 'V', 2),
  (47, 'Transportes Celulosa Litoral',     'S.A.',   'Ruta 2 km 307',                 'Fray Bentos',            'FORESTAL',     14, 60, null, 'V', 1),
  (48, 'Maderas en Ruta',                  'S.R.L.', 'Ruta 30 km 12',                 'Tranqueras',             'FORESTAL',      3, 60, null, 'X', 3),
  (49, 'Transporte Forestal Varela',       'S.R.L.', 'Ruta 8 km 305',                 'José Pedro Varela',      'FORESTAL',      4, 60, null, 'V', 1),
  (50, 'Rollizos Uruguay',                 'S.A.',   'Ruta 5 km 253',                 'Paso de los Toros',      'FORESTAL',      8, 12, null, 'V', 1),
  (51, 'Logística Puerto Libre',           'S.A.',   'Rambla 25 de Agosto 528',       'Montevideo',             'OTRO',         12, 60, null, 'V', 1),
  (52, 'Transportes Contenedores del Río', 'S.A.',   'Av. Carlos María Ramírez 860',  'Montevideo',             'OTRO',         10, 60, null, 'V', 1),
  (53, 'Mudanzas y Cargas Pocitos',        'S.R.L.', 'Juan Benito Blanco 1140',       'Montevideo',             'OTRO',          4, 60, null, 'V', 0),
  (54, 'Química en Ruta',                  'S.A.',   'Camino Carrasco 7420',          'Montevideo',             'OTRO',          5, 60, null, 'V', 2),
  (55, 'Transportes Multicarga Salto',     'S.R.L.', 'Ruta 3 km 497',                 'Salto',                  'OTRO',          6, 60, null, 'V', 1),
  (56, 'Express Logística Oriental',       'S.A.',   'Ruta 8 km 17',                  'Montevideo',             'OTRO',          7, 60, null, 'V', 1),
  (57, 'Fletes Express Artigas',           'S.R.L.', 'Av. Lecueder 470',              'Artigas',                'OTRO',          3, 60, null, null, 2),
  (58, 'Transportes Rivera Frontera',      'Ltda.',  'Sarandí 960',                   'Rivera',                 'OTRO',          4, 60, null, 'V', 3),
  (59, 'Cargas Generales Rocha',           'S.R.L.', 'Ruta 9 km 210',                 'Rocha',                  'OTRO',          3, 60, null, 'V', 1),
  (60, 'Distribuidora Ciudad Vieja',       'S.R.L.', 'Piedras 395',                   'Montevideo',             'OTRO',          3, 60,   75, 'X', 2);

alter table pub_empresas add column id uuid, add column nchoferes integer;
update pub_empresas set id = md5('pub-empresa-' || n)::uuid, nchoferes = ceil(flota * 1.2)::integer;

-- Bases cargadas con el viejo informacion-publica.sql: guias, vehiculos e
-- infracciones de las "Carga Demo NN" (las infracciones solo si nadie las toco desde la app)
delete from guias
where id in (
  select md5('pub-guia-' || n || '-' || m || '-' || k)::uuid
  from generate_series(1, 26) as n, generate_series(0, 11) as m, generate_series(1, 3) as k
);

create temp table pub_viejas on commit drop as
select i.id
from infracciones i
where i.clave_hecho like 'SEED-PUBLICO:%'
  and not exists (select 1 from auditorias_infraccion a where a.infraccion_id = i.id);
delete from resoluciones where infraccion_id in (select id from pub_viejas);
delete from descargos where infraccion_id in (select id from pub_viejas);
delete from notificaciones where infraccion_id in (select id from pub_viejas);
delete from infracciones where id in (select id from pub_viejas);

delete from vehiculos v
where v.matricula like 'XPB%'
  and v.empresa_id in (select id from pub_empresas)
  and not exists (select 1 from guias g where g.vehiculo_id = v.id)
  and not exists (select 1 from infracciones i where i.vehiculo_id = v.id);

-- Empresas. El numero es un RUT de 12 digitos (21 + 6 + 001 + verificador)
insert into empresas (id, numero, nombre, razon_social, direccion, rubro, fecha_baja, creado, actualizado)
select
  e.id,
  '21' || lpad(((e.n * 104729) % 900000 + 100000)::text, 6, '0') || '001' || (e.n * 7 % 10),
  e.nombre,
  e.nombre || ' ' || e.sociedad,
  e.direccion || ', ' || e.ciudad,
  e.rubro,
  case when e.baja is not null then now() - make_interval(days => e.baja) end,
  now() - make_interval(months => e.alta, days => e.n),
  now() - make_interval(days => coalesce(e.baja, e.n % 40))
from pub_empresas e
on conflict (id) do update set
  numero = excluded.numero,
  nombre = excluded.nombre,
  razon_social = excluded.razon_social,
  direccion = excluded.direccion,
  rubro = excluded.rubro,
  fecha_baja = coalesce(empresas.fecha_baja, excluded.fecha_baja);

-- Permisos: vigentes por 1 a 24 meses mas, o vencidos hace 3 semanas a 7 meses
insert into permisos (id, empresa_id, codigo_validacion, fecha_vencimiento)
select
  md5('pub-permiso-' || e.n)::uuid,
  e.id,
  upper(substr(md5('pub-codigo-' || e.n), 1, 4) || '-' || substr(md5('pub-codigo-' || e.n), 5, 4) || '-' || substr(md5('pub-codigo-' || e.n), 9, 4)),
  case
    when e.permiso = 'V' then pg_temp.hoy() + 30 + pg_temp.h('pub-permiso-' || e.n) % 700
    else pg_temp.hoy() - 20 - pg_temp.h('pub-permiso-' || e.n) % 200
  end
from pub_empresas e
where e.permiso is not null
on conflict (id) do update set
  codigo_validacion = excluded.codigo_validacion,
  fecha_vencimiento = excluded.fecha_vencimiento;

delete from permisos
where empresa_id in (select id from pub_empresas where permiso is null);

-- Vehiculos. Matricula: letra del departamento de la empresa, dos letras y
-- cuatro digitos (los digitos ya son unicos entre todas)
insert into vehiculos (id, matricula, marca, modelo, capacidad, peso, empresa_id, creado, actualizado)
select
  md5('pub-vehiculo-' || e.n || '-' || v)::uuid,
  c.depto || chr(65 + x.h % 26) || chr(65 + (x.h / 26) % 26) || lpad((((e.n * 100 + v) * 7919) % 10000)::text, 4, '0'),
  m.marca,
  m.modelo,
  m.cap_min + ((x.h / 676) % ((m.cap_max - m.cap_min) / 500 + 1)) * 500,
  m.tara + ((x.h / 7) % 9) * 100,
  e.id,
  now() - make_interval(months => least(e.alta, 6 + x.h % 54), days => x.h % 28),
  now() - make_interval(days => x.h % 90)
from pub_empresas e
join pub_ciudades c on c.nombre = e.ciudad
join pub_rubros r on r.rubro = e.rubro
cross join generate_series(1, e.flota) as v
cross join lateral (select pg_temp.h('pub-vehiculo-' || e.n || '-' || v) as h) x
join pub_modelos m on m.id = r.modelos[1 + x.h % cardinality(r.modelos)]
on conflict (id) do update set
  matricula = excluded.matricula,
  marca = excluded.marca,
  modelo = excluded.modelo,
  capacidad = excluded.capacidad,
  peso = excluded.peso;

-- PNC e ITV: casi todos vigentes, uno de cada 25 vencido
insert into permisos_nacionales_circulacion (id, numero, fecha_vencimiento, vehiculo_id)
select
  md5('pub-pnc-' || e.n || '-' || v)::uuid,
  'PNC-' || (2024 + x.h % 3) || '-' || lpad((x.h % 1000000)::text, 6, '0'),
  case when x.h % 25 = 0 then pg_temp.hoy() - 5 - x.h % 90 else pg_temp.hoy() + 20 + x.h % 700 end,
  md5('pub-vehiculo-' || e.n || '-' || v)::uuid
from pub_empresas e
cross join generate_series(1, e.flota) as v
cross join lateral (select pg_temp.h('pub-pnc-' || e.n || '-' || v) as h) x
on conflict do nothing;

insert into inspecciones_tecnicas_vehiculares (id, fecha_vencimiento, vehiculo_id)
select
  md5('pub-itv-' || e.n || '-' || v)::uuid,
  case when x.h % 25 = 0 then pg_temp.hoy() - 3 - x.h % 60 else pg_temp.hoy() + 15 + x.h % 360 end,
  md5('pub-vehiculo-' || e.n || '-' || v)::uuid
from pub_empresas e
cross join generate_series(1, e.flota) as v
cross join lateral (select pg_temp.h('pub-itv-' || e.n || '-' || v) as h) x
on conflict do nothing;

-- Choferes (un 20% mas que vehiculos). Cedulas 600.xxxx-x, que no usa seed.sh
insert into usuarios (id, ci, nombre, apellido, fecha_nacimiento, creado, actualizado)
select
  md5('pub-usuario-' || e.n || '-' || c)::uuid,
  pg_temp.ci(6000000 + e.n * 100 + c),
  (array['Juan', 'Carlos', 'José', 'Luis', 'Jorge', 'Martín', 'Diego', 'Pablo', 'Marcelo', 'Fernando',
         'Gustavo', 'Daniel', 'Sebastián', 'Andrés', 'Rodrigo', 'Gonzalo', 'Javier', 'Ricardo', 'Alejandro', 'Nicolás',
         'Federico', 'Matías', 'Walter', 'Héctor', 'Raúl', 'Sergio', 'Gabriel', 'Leonardo', 'Mauricio', 'Álvaro',
         'Claudia', 'Andrea', 'Patricia', 'Valeria', 'Silvana', 'Mariela'])[1 + x.h % 36],
  (array['Rodríguez', 'González', 'Fernández', 'García', 'López', 'Martínez', 'Pérez', 'Sosa', 'Silva', 'Díaz',
         'Suárez', 'Ramírez', 'Álvarez', 'Benítez', 'Acosta', 'Cabrera', 'Núñez', 'Méndez', 'Olivera', 'Pereira',
         'Castro', 'Romero', 'Ferreira', 'Da Silva', 'De León', 'Morales', 'Techera', 'Cardozo', 'Viera', 'Correa',
         'Machado', 'Píriz', 'Bentancor', 'Cáceres', 'Medina', 'Gómez', 'Hernández', 'Vázquez', 'Ríos', 'Rocha',
         'Duarte', 'Moreira', 'Barreto', 'Larrosa', 'Carballo', 'Figueroa', 'Dos Santos', 'Lima', 'Arbelo', 'Clavijo'])[1 + (x.h / 36) % 50]
    || ' ' ||
  (array['Rodríguez', 'González', 'Fernández', 'García', 'López', 'Martínez', 'Pérez', 'Sosa', 'Silva', 'Díaz',
         'Suárez', 'Ramírez', 'Álvarez', 'Benítez', 'Acosta', 'Cabrera', 'Núñez', 'Méndez', 'Olivera', 'Pereira',
         'Castro', 'Romero', 'Ferreira', 'Da Silva', 'De León', 'Morales', 'Techera', 'Cardozo', 'Viera', 'Correa',
         'Machado', 'Píriz', 'Bentancor', 'Cáceres', 'Medina', 'Gómez', 'Hernández', 'Vázquez', 'Ríos', 'Rocha',
         'Duarte', 'Moreira', 'Barreto', 'Larrosa', 'Carballo', 'Figueroa', 'Dos Santos', 'Lima', 'Arbelo', 'Clavijo'])[1 + (x.h / 1800) % 50],
  date '1966-01-01' + (x.h / 7) % 11700,
  now() - make_interval(months => least(e.alta, 3 + x.h % 50)),
  now() - make_interval(days => x.h % 60)
from pub_empresas e
cross join generate_series(1, e.nchoferes) as c
cross join lateral (select pg_temp.h('pub-usuario-' || e.n || '-' || c) as h) x
on conflict do nothing;

insert into choferes (id, usuario_id, creado, actualizado)
select md5('pub-chofer-' || e.n || '-' || c)::uuid, md5('pub-usuario-' || e.n || '-' || c)::uuid, u.creado, u.creado
from pub_empresas e
cross join generate_series(1, e.nchoferes) as c
join usuarios u on u.id = md5('pub-usuario-' || e.n || '-' || c)::uuid
on conflict do nothing;

insert into choferes_empresas (chofer_id, empresa_id)
select md5('pub-chofer-' || e.n || '-' || c)::uuid, e.id
from pub_empresas e
cross join generate_series(1, e.nchoferes) as c
on conflict do nothing;

-- Guias de los ultimos 13 meses. Cada vehiculo hace viajes_mes viajes por
-- mes, por la estacionalidad del rubro, un crecimiento de 0,6% por mes y un
-- ruido de +-30%; repartidos en el mes y sin domingos. El 3% no se realizo
create temp table pub_guias on commit drop as
select
  md5(b.clave)::uuid as id,
  f.fecha,
  b.*
from (
  select
    e.n, e.id as empresa_id, e.rubro, e.ciudad, e.flota, e.nchoferes, e.baja,
    r.local_pct, r.origenes, r.destinos, r.tipos,
    ms.inicio, v, k, cant.cantidad,
    (ms.inicio + interval '1 month')::date - ms.inicio as dias,
    'pub-guia-' || e.n || '-' || to_char(ms.inicio, 'YYYY-MM') || '-' || v || '-' || k as clave
  from pub_empresas e
  join pub_rubros r on r.rubro = e.rubro
  cross join generate_series(0, 12) as m
  cross join lateral (select (date_trunc('month', pg_temp.hoy()) - make_interval(months => m))::date as inicio) ms
  cross join generate_series(1, e.flota) as v
  cross join lateral (
    select round(
      r.viajes_mes
      * r.estacional[extract(month from ms.inicio)::integer]
      * (1 - 0.006 * m)
      * (0.7 + (pg_temp.h('pub-ruido-' || e.n || '-' || v || '-' || to_char(ms.inicio, 'YYYY-MM')) % 61) / 100.0)
    )::integer as cantidad
  ) cant
  cross join generate_series(1, cant.cantidad) as k
  where m < e.alta
) b
cross join lateral (
  select b.inicio + least(b.dias - 1, floor((b.k - 1 + (pg_temp.h(b.clave || '-dia') % 100) / 100.0) * b.dias / b.cantidad)::integer) as d
) d0
cross join lateral (
  select case
    when extract(isodow from d0.d) <> 7 then d0.d
    when d0.d = b.inicio then d0.d + 1
    else d0.d - 1
  end as fecha
) f
where f.fecha < pg_temp.hoy()
  and (b.baja is null or f.fecha < pg_temp.hoy() - b.baja);

-- Guias pendientes para los proximos 10 dias (empresas activas)
insert into pub_guias
select
  md5(b.clave)::uuid, b.fecha,
  e.n, e.id, e.rubro, e.ciudad, e.flota, e.nchoferes, e.baja,
  r.local_pct, r.origenes, r.destinos, r.tipos,
  date_trunc('month', b.fecha)::date, v, 0, 0, 0, b.clave
from pub_empresas e
join pub_rubros r on r.rubro = e.rubro
cross join generate_series(1, e.flota) as v
cross join generate_series(1, 10) as dd
cross join lateral (
  select pg_temp.hoy() + dd as fecha,
         'pub-guia-pendiente-' || e.n || '-' || v || '-' || (pg_temp.hoy() + dd) as clave
) b
where e.baja is null
  and extract(isodow from b.fecha) <> 7
  and pg_temp.h(b.clave) % 100 < 18;

insert into guias (id, fecha, origen, destino, ubicacion_origen, ubicacion_destino, tipo_carga, rubro_cliente, peso_carga, estado, empresa_id, chofer_id, vehiculo_id, creado, actualizado)
select
  g.id,
  g.fecha,
  o.origen,
  d.destino,
  ST_SetSRID(ST_MakePoint(co.lon, co.lat), 4326)::geography,
  ST_SetSRID(ST_MakePoint(cd.lon, cd.lat), 4326)::geography,
  case when g.n = 54 then 'PELIGROSA' else g.tipos[1 + x.h3 % cardinality(g.tipos)] end,
  case
    when g.rubro <> 'OTRO' and x.h4 % 100 < 80 then g.rubro
    else (array['AGROPECUARIO', 'ALIMENTOS', 'COMBUSTIBLES', 'CONSTRUCCION', 'FORESTAL', 'OTRO', 'OTRO', 'OTRO'])[1 + x.h4 % 8]
  end,
  round(veh.capacidad * (0.62 + (x.h5 % 35) / 100.0) / 10) * 10,
  case
    when g.fecha >= pg_temp.hoy() then 'PENDIENTE'
    when x.h5 % 100 < 3 then 'NO_REALIZADA'
    else 'FINALIZADA'
  end,
  g.empresa_id,
  md5('pub-chofer-' || g.n || '-' || ((g.v - 1 + case when g.k % 4 = 0 then g.flota else 0 end) % g.nchoferes + 1))::uuid,
  veh.id,
  pg_temp.ts_dia(least(g.fecha, pg_temp.hoy()) - 1 - x.h1 % 4, 480 + x.h2 % 600),
  pg_temp.ts_dia(least(g.fecha, pg_temp.hoy()) - 1 - x.h1 % 4, 480 + x.h2 % 600)
from pub_guias g
join vehiculos veh on veh.id = md5('pub-vehiculo-' || g.n || '-' || g.v)::uuid
cross join lateral (
  select pg_temp.h(g.clave || '-1') as h1, pg_temp.h(g.clave || '-2') as h2, pg_temp.h(g.clave || '-3') as h3,
         pg_temp.h(g.clave || '-4') as h4, pg_temp.h(g.clave || '-5') as h5
) x
cross join lateral (
  select case when x.h1 % 100 < g.local_pct then g.ciudad else g.origenes[1 + x.h2 % cardinality(g.origenes)] end as origen
) o
cross join lateral (
  select g.destinos[1 + x.h3 % cardinality(g.destinos)] as d1, g.destinos[1 + (x.h3 + 1) % cardinality(g.destinos)] as d2
) dd
cross join lateral (
  select case
    when dd.d1 <> o.origen then dd.d1
    when dd.d2 <> o.origen then dd.d2
    when o.origen <> 'Montevideo' then 'Montevideo'
    else 'Canelones'
  end as destino
) d
join pub_ciudades co on co.nombre = o.origen
join pub_ciudades cd on cd.nombre = d.destino
on conflict (id) do nothing;

-- Infracciones a partir de las guias finalizadas: cada 10.000 viajes, 10 en
-- una empresa cumplidora a 170 en una reincidente. Como mucho 4 por empresa y
-- tipo. Detecciones de madrugada (auditorias nocturnas) o al terminar el viaje
create temp table pub_infracciones on commit drop as
with cand as (
  select
    g.id as guia_id, g.fecha, g.empresa_id, g.vehiculo_id, g.peso_carga,
    veh.matricula, veh.capacidad, veh.peso as tara,
    e.perfil,
    pg_temp.h('pub-infraccion-' || g.id) as h,
    pg_temp.h('pub-infraccion-' || g.id || '-b') as h2
  from guias g
  join pub_empresas e on e.id = g.empresa_id
  join vehiculos veh on veh.id = g.vehiculo_id
  where g.estado = 'FINALIZADA'
), elegidas as (
  select
    c.*,
    case
      when (c.h / 10000) % 100 < 22 then 'EXCESO_DE_CARGA_EXPLICITO'
      when (c.h / 10000) % 100 < 42 then 'DESVIO_DE_RUTA'
      when (c.h / 10000) % 100 < 56 then 'VEHICULO_SIN_HABILITACION_VIGENTE'
      when (c.h / 10000) % 100 < 68 then 'EVENTO_NO_NOTIFICADO'
      when (c.h / 10000) % 100 < 79 then 'EXCESO_DE_CARGA_IMPLICITO'
      when (c.h / 10000) % 100 < 90 then 'VIAJE_SIN_GUIA'
      else 'SECUENCIA_DE_EVENTOS_IMPOSIBLE'
    end as tipo
  from cand c
  where c.h % 10000 < (array[10, 35, 80, 170])[c.perfil + 1]
), limitadas as (
  select *, row_number() over (partition by empresa_id, tipo order by fecha desc, guia_id) as orden
  from elegidas
), tiempos as (
  select
    l.*,
    pg_temp.ts_dia(l.fecha, 300 + l.h2 % 300) as inicio_viaje,
    pg_temp.ts_dia(l.fecha, 300 + l.h2 % 300) + make_interval(mins => 120 + (l.h2 / 300) % 420) as fin_viaje
  from limitadas l
  where l.orden <= 4
), deteccion as (
  select
    t.*,
    case
      when t.tipo = 'VIAJE_SIN_GUIA' then pg_temp.ts_dia(t.fecha + 2, 120 + t.h2 % 90)
      when t.tipo in ('VEHICULO_SIN_HABILITACION_VIGENTE', 'EXCESO_DE_CARGA_EXPLICITO') then pg_temp.ts_dia(t.fecha + 1, 120 + t.h2 % 90)
      else t.fin_viaje + make_interval(mins => 1 + t.h2 % 20)
    end as detectada,
    (t.h2 / 1000) % 100 < 40 as con_descargo
  from tiempos t
), resolucion as (
  select
    d.*,
    case when d.con_descargo then d.detectada + make_interval(hours => 6 + (d.h2 / 100) % 90) end as descargo_en,
    coalesce(
      case when d.con_descargo then d.detectada + make_interval(hours => 6 + (d.h2 / 100) % 90) end,
      d.detectada + interval '5 days'
    ) + make_interval(days => 1 + (d.h2 / 7) % 5, hours => 2 + (d.h2 / 11) % 6) as resuelta_en
  from deteccion d
)
select
  md5('pub-infraccion-' || r.guia_id || '-' || r.tipo)::uuid as id,
  r.*,
  case
    when r.resuelta_en <= now() then
      case
        when r.con_descargo and (r.h2 / 13) % 100 < 40 then 'DESESTIMADA'
        when not r.con_descargo and (r.h2 / 13) % 100 < 4 then 'DESESTIMADA'
        else 'CONFIRMADA'
      end
    when r.descargo_en <= now() then 'EN_DESCARGO'
    else 'NOTIFICADA'
  end as estado
from resolucion r
where r.detectada <= now();

insert into infracciones (id, empresa_id, vehiculo_id, tipo, estado, clave_hecho, evidencia, limite_descargo, creado, actualizado)
select
  i.id,
  i.empresa_id,
  i.vehiculo_id,
  i.tipo,
  i.estado,
  'SEED-PUB:' || i.tipo || ':' || i.guia_id,
  case i.tipo
    when 'EXCESO_DE_CARGA_EXPLICITO' then (
      select jsonb_build_object(
        'matricula', i.matricula,
        'fechaPesaje', pg_temp.instante(i.inicio_viaje + make_interval(mins => 40 + i.h % 200)),
        'pesoRegistrado', i.tara + i.capacidad + tol + exceso,
        'pesoVehiculo', i.tara,
        'capacidad', i.capacidad,
        'toleranciaKg', tol,
        'pesoMaximoPermitido', i.tara + i.capacidad + tol,
        'exceso', exceso)
      from (select round(i.capacidad * c.tolerancia_exceso_carga / 100) as tol, 250 + (i.h % 380) * 10 as exceso from configuraciones_sistema c limit 1) x)
    when 'EXCESO_DE_CARGA_IMPLICITO' then (
      select jsonb_build_object(
        'guiaId', i.guia_id::text,
        'matricula', i.matricula,
        'inicioViaje', pg_temp.instante(i.inicio_viaje),
        'finViaje', pg_temp.instante(i.fin_viaje),
        'cargaAcumulada', i.capacidad + tol + exceso,
        'pesoVehiculo', i.tara,
        'capacidad', i.capacidad,
        'toleranciaKg', tol,
        'cargaMaximaPermitida', i.capacidad + tol,
        'exceso', exceso)
      from (select round(i.capacidad * c.tolerancia_exceso_carga / 100) as tol, 300 + (i.h % 400) * 10 as exceso from configuraciones_sistema c limit 1) x)
    when 'EVENTO_NO_NOTIFICADO' then (
      select jsonb_build_object(
        'guiaId', i.guia_id::text,
        'matricula', i.matricula,
        'inicioViaje', pg_temp.instante(i.inicio_viaje),
        'finViaje', pg_temp.instante(i.fin_viaje),
        'pesajeAnterior', jsonb_build_object('fecha', pg_temp.instante(i.inicio_viaje + interval '50 minutes'), 'peso', anterior),
        'pesajeSiguiente', jsonb_build_object('fecha', pg_temp.instante(i.inicio_viaje + (i.fin_viaje - i.inicio_viaje) * 0.7), 'peso', anterior + diferencia),
        'diferencia', diferencia,
        'toleranciaKg', round(anterior * c.tolerancia_diferencia_peso_balanzas / 100))
      from configuraciones_sistema c,
           lateral (select i.tara + i.peso_carga as anterior, -(1500 + (i.h % 600) * 10) as diferencia) x
      limit 1)
    when 'SECUENCIA_DE_EVENTOS_IMPOSIBLE' then jsonb_build_object(
        'guiaId', i.guia_id::text,
        'matricula', i.matricula,
        'inicioViaje', pg_temp.instante(i.inicio_viaje),
        'finViaje', pg_temp.instante(i.fin_viaje),
        'inconsistencias', jsonb_build_array(jsonb_build_object(
          'cargaAntes', round(i.peso_carga * 0.4 / 10) * 10,
          'pesoDescargado', round(i.peso_carga * 0.4 / 10) * 10 + 1000 + (i.h % 400) * 10,
          'eventos', '[]'::jsonb)))
    when 'DESVIO_DE_RUTA' then (
      select jsonb_build_object(
        'guiaId', i.guia_id::text,
        'matricula', i.matricula,
        'inicioViaje', pg_temp.instante(i.inicio_viaje),
        'finViaje', pg_temp.instante(i.fin_viaje),
        'toleranciaMetros', c.tolerancia_desvio_ruta,
        'mayorDesvioMetros', round(c.tolerancia_desvio_ruta + 1500 + (i.h % 2200000) / 100.0, 2),
        'posicionesFueraDeTolerancia', 3 + i.h % 35,
        'posicionesAuditadas', (extract(epoch from i.fin_viaje - i.inicio_viaje) / 300)::integer + 1)
      from configuraciones_sistema c limit 1)
    when 'VEHICULO_SIN_HABILITACION_VIGENTE' then jsonb_build_object(
        'matricula', i.matricula,
        'fecha', i.fecha::text,
        'vencimientoPermisoNacionalDeCirculacion', (i.fecha + case when i.h % 2 = 0 then -(2 + i.h % 60) else 30 + i.h % 300 end)::text,
        'permisoNacionalDeCirculacionVigente', i.h % 2 = 1,
        'vencimientoInspeccionTecnicaVehicular', (i.fecha + case when i.h % 2 = 1 then -(2 + i.h % 45) else 40 + i.h % 300 end)::text,
        'inspeccionTecnicaVehicularVigente', i.h % 2 = 0,
        'cantidadEventosTracking', (extract(epoch from i.fin_viaje - i.inicio_viaje) / 300)::integer + 1)
    when 'VIAJE_SIN_GUIA' then jsonb_build_object(
        'matricula', i.matricula,
        'fecha', (i.fecha + 1)::text,
        'cantidadEventosTracking', 12 + i.h % 90)
  end,
  i.detectada + interval '5 days',
  i.detectada,
  greatest(i.detectada, case when i.estado in ('CONFIRMADA', 'DESESTIMADA') then i.resuelta_en when i.estado = 'EN_DESCARGO' then i.descargo_en else i.detectada end)
from pub_infracciones i
on conflict (id) do nothing;

-- Lo que cuelga de cada infraccion, solo si quedo en el estado calculado (si
-- ya existia de una corrida anterior con otro estado, no se toca)
create temp table pub_resueltas on commit drop as
select p.*
from pub_infracciones p
join infracciones i on i.id = p.id and i.estado = p.estado;

create temp table pub_textos (tipo text, clase text, textos text[]) on commit drop;
insert into pub_textos values
  ('EXCESO_DE_CARGA_EXPLICITO', 'DESCARGO', array[
    'La diferencia se debe a que el grano tenía más humedad que la declarada por el cliente. Adjuntamos el remito del productor y pedimos que se tenga en cuenta que el peso de la guía es el que informó el cargador.',
    'El pesaje se hizo con el vehículo en pendiente y con viento fuerte. Pedimos que se compare con el ticket de la balanza de destino, que registró un peso dentro de lo permitido.']),
  ('EXCESO_DE_CARGA_IMPLICITO', 'DESCARGO', array[
    'La segunda carga registrada fue una reubicación de mercadería que ya estaba en el camión, no carga adicional. El chofer registró el evento por error.',
    'El cliente agregó pallets en el punto de carga sin avisarle al chofer. Ya se instruyó al personal para verificar el peso antes de salir.']),
  ('EVENTO_NO_NOTIFICADO', 'DESCARGO', array[
    'Hubo una descarga parcial en un destino intermedio acordada con el cliente. El chofer no la pudo registrar en la aplicación porque no había señal en la zona.',
    'El celular del chofer se quedó sin batería en ese tramo. La descarga figura en el remito firmado por el receptor, que adjuntamos.']),
  ('SECUENCIA_DE_EVENTOS_IMPOSIBLE', 'DESCARGO', array[
    'El chofer ingresó el peso de la descarga en toneladas en lugar de kilogramos y lo corrigió en el evento siguiente. Fue un error de digitación.',
    'La misma descarga quedó registrada dos veces porque la aplicación reintentó el envío al recuperar la conexión.']),
  ('DESVIO_DE_RUTA', 'DESCARGO', array[
    'La ruta prevista estaba cortada por obras y el chofer tomó el desvío señalizado. Adjuntamos foto del cartel.',
    'El chofer se desvió para cargar combustible y descansar en una estación de servicio, dentro de las horas de manejo permitidas.',
    'Por la crecida el tránsito pesado fue desviado por caminos departamentales.']),
  ('VEHICULO_SIN_HABILITACION_VIGENTE', 'DESCARGO', array[
    'La renovación se tramitó antes del vencimiento y la demora fue del organismo. Adjuntamos la constancia de inicio de trámite.',
    'El vehículo tenía la inspección técnica agendada para la semana siguiente; se hizo y se aprobó, adjuntamos el certificado.']),
  ('VIAJE_SIN_GUIA', 'DESCARGO', array[
    'El vehículo se trasladó vacío al taller para mantenimiento, por lo que no correspondía emitir guía.',
    'Fue un traslado sin carga entre nuestras bases. Entendemos que no requiere guía.']),
  ('EXCESO_DE_CARGA_EXPLICITO', 'CONFIRMADA', array[
    'Se confirma la infracción. El pesaje supera el peso máximo permitido aun aplicando la tolerancia configurada y la balanza tenía la calibración vigente.',
    'Se confirma la infracción. La empresa no presentó elementos que desvirtúen el pesaje registrado; el exceso supera la tolerancia admitida.']),
  ('EXCESO_DE_CARGA_IMPLICITO', 'CONFIRMADA', array[
    'Se confirma la infracción. La carga acumulada según los eventos notificados por la propia empresa supera la capacidad del vehículo más la tolerancia.',
    'Se confirma la infracción. Los eventos de carga del viaje no se corrigieron y su suma excede la carga máxima permitida.']),
  ('EVENTO_NO_NOTIFICADO', 'CONFIRMADA', array[
    'Se confirma la infracción. Entre los dos pesajes la diferencia supera la tolerancia de las balanzas y no hay ningún evento de carga o descarga que la explique.',
    'Se confirma la infracción. El descargo no acredita la descarga intermedia: el remito presentado no tiene fecha ni hora.']),
  ('SECUENCIA_DE_EVENTOS_IMPOSIBLE', 'CONFIRMADA', array[
    'Se confirma la infracción. La secuencia de eventos registrada no es posible: se descargó más peso del que el vehículo tenía cargado.',
    'Se confirma la infracción. La empresa no corrigió los eventos durante el viaje y la inconsistencia se mantiene.']),
  ('DESVIO_DE_RUTA', 'CONFIRMADA', array[
    'Se confirma la infracción. Las posiciones de tracking se apartan de la ruta esperada más allá de la tolerancia y no consta ningún corte de ruta en el tramo para esa fecha.',
    'Se confirma la infracción. La detención en una estación de servicio no explica la distancia recorrida fuera de la ruta.']),
  ('VEHICULO_SIN_HABILITACION_VIGENTE', 'CONFIRMADA', array[
    'Se confirma la infracción. A la fecha del viaje la habilitación del vehículo estaba vencida y la normativa exige que esté vigente para circular.',
    'Se confirma la infracción. La constancia de trámite no habilita a circular; el vehículo no debió asignarse a viajes hasta tener la habilitación vigente.']),
  ('VIAJE_SIN_GUIA', 'CONFIRMADA', array[
    'Se confirma la infracción. El tracking registra al vehículo circulando por ruta nacional sin ninguna guía emitida para ese día.',
    'Se confirma la infracción. Venció el plazo de descargo sin que la empresa se presentara y el recorrido no corresponde a ninguna guía.']),
  ('EXCESO_DE_CARGA_EXPLICITO', 'DESESTIMADA', array[
    'Se desestima la infracción. El ticket de la balanza de destino y el remito del cargador muestran un peso dentro de lo permitido; el pesaje en ruta no es concluyente.',
    'Se desestima la infracción. Según el informe técnico del nodo, la balanza tuvo una falla de calibración ese día.']),
  ('EXCESO_DE_CARGA_IMPLICITO', 'DESESTIMADA', array[
    'Se desestima la infracción. Se verificó con el cliente que la carga duplicada corresponde a una reubicación de la mercadería.',
    'Se desestima la infracción. El pesaje posterior en balanza confirma que la carga real estaba dentro de la capacidad del vehículo.']),
  ('EVENTO_NO_NOTIFICADO', 'DESESTIMADA', array[
    'Se desestima la infracción. El remito firmado por el receptor acredita la descarga intermedia y la falta de señal es consistente con el tracking.',
    'Se desestima la infracción. La diferencia entre balanzas se explica por la tolerancia combinada de ambos equipos.']),
  ('SECUENCIA_DE_EVENTOS_IMPOSIBLE', 'DESESTIMADA', array[
    'Se desestima la infracción. Se acreditó un error de digitación en la unidad del peso, corregido en el evento siguiente.',
    'Se desestima la infracción. El evento duplicado se generó por un reintento de la aplicación al recuperar la conexión.']),
  ('DESVIO_DE_RUTA', 'DESESTIMADA', array[
    'Se desestima la infracción. Vialidad confirmó el corte del tramo por obras y el desvío seguido es el señalizado.',
    'Se desestima la infracción. El desvío coincide con el cierre de la ruta por la crecida informado para esa fecha.']),
  ('VEHICULO_SIN_HABILITACION_VIGENTE', 'DESESTIMADA', array[
    'Se desestima la infracción. La empresa acreditó que la habilitación se había renovado antes del viaje y el registro no estaba actualizado.',
    'Se desestima la infracción. El certificado presentado muestra la inspección técnica aprobada antes del viaje.']),
  ('VIAJE_SIN_GUIA', 'DESESTIMADA', array[
    'Se desestima la infracción. Se acreditó con la orden de servicio que el vehículo circuló vacío hacia el taller.',
    'Se desestima la infracción. Fue un traslado sin carga entre bases de la empresa, que no requiere guía.']);

insert into descargos (id, infraccion_id, fecha, descripcion, creado, actualizado)
select
  md5('pub-descargo-' || p.id)::uuid,
  p.id,
  (p.descargo_en at time zone 'America/Montevideo')::date,
  t.textos[1 + p.h % cardinality(t.textos)],
  p.descargo_en,
  p.descargo_en
from pub_resueltas p
join pub_textos t on t.tipo = p.tipo and t.clase = 'DESCARGO'
where p.con_descargo and p.descargo_en <= now()
on conflict do nothing;

-- Las resuelven los dos funcionarios de seed.sh
insert into resoluciones (id, infraccion_id, fecha, fundamento, autor_id, creado, actualizado)
select
  md5('pub-resolucion-' || p.id)::uuid,
  p.id,
  (p.resuelta_en at time zone 'America/Montevideo')::date,
  t.textos[1 + (p.h / 3) % cardinality(t.textos)],
  case when p.h % 2 = 0 then '00000000-0000-0000-0000-000000000003'::uuid else '00000000-0000-0000-0000-000000000004'::uuid end,
  p.resuelta_en,
  p.resuelta_en
from pub_resueltas p
join pub_textos t on t.tipo = p.tipo and t.clase = p.estado
where p.estado in ('CONFIRMADA', 'DESESTIMADA')
on conflict do nothing;

insert into auditorias_infraccion (id, timestamp, accion, estado_anterior, estado_nuevo, infraccion_id, usuario_id)
select md5('pub-auditoria-' || p.id || '-DETECCION')::uuid, p.detectada, 'DETECCION', null, 'NOTIFICADA', p.id, null::uuid
from pub_resueltas p
union all
select md5('pub-auditoria-' || p.id || '-DESCARGO')::uuid, p.descargo_en, 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO', p.id, null
from pub_resueltas p
where p.con_descargo and p.descargo_en <= now()
union all
select
  md5('pub-auditoria-' || p.id || '-RESOLUCION')::uuid,
  p.resuelta_en,
  case p.estado when 'CONFIRMADA' then 'CONFIRMACION' else 'DESESTIMACION' end,
  case when p.con_descargo then 'EN_DESCARGO' else 'NOTIFICADA' end,
  p.estado,
  p.id,
  case when p.h % 2 = 0 then '00000000-0000-0000-0000-000000000003'::uuid else '00000000-0000-0000-0000-000000000004'::uuid end
from pub_resueltas p
where p.estado in ('CONFIRMADA', 'DESESTIMADA')
on conflict do nothing;

commit;

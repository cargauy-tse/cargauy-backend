-- Datos que necesitan los scripts de k6 y el monitor: ids de usuarios por rol
-- (para firmar sus JWT), y muestras de guias, infracciones y permisos para
-- armar consultas que existan. Devuelve un solo JSON; lo guarda
-- perf/preparar.sh en perf/out/usuarios.json.
--
-- Funciona con el seed solo o con el seed + volumen.sql.

\pset tuples_only on
\pset format unaligned

with encargados as materialized (
    -- Un encargado por empresa activa (hasta 1000), con sus guias e
    -- infracciones mas recientes: las paginas de detalle consultan esas
    select distinct on (e.id)
        u.id as usuario_id,
        e.id as empresa_id
    from encargados_empresa ee
    join usuarios u on u.id = ee.usuario_id and u.fecha_baja is null
    join encargados_empresa_empresas x on x.encargado_empresa_id = ee.id
    join empresas e on e.id = x.empresa_id and e.fecha_baja is null
    order by e.id, u.ci
    limit 1000
),
-- Una sola pasada por tabla (guias.empresa_id no tiene indice: una
-- subconsulta por encargado recorreria las guias mil veces)
guias_recientes as materialized (
    select empresa_id, id from (
        select empresa_id, id,
            row_number() over (partition by empresa_id order by fecha desc) as n
        from guias
        where empresa_id in (select empresa_id from encargados)
    ) g
    where n <= 5
),
infracciones_recientes as materialized (
    select empresa_id, id from (
        select empresa_id, id,
            row_number() over (partition by empresa_id order by creado desc) as n
        from infracciones
        where empresa_id in (select empresa_id from encargados)
    ) i
    where n <= 3
)
select json_build_object(
    'generado', now(),
    'encargados', (
        select coalesce(json_agg(json_build_object(
            'usuarioId', en.usuario_id,
            'empresaId', en.empresa_id,
            'guias', coalesce((
                select json_agg(g.id) from guias_recientes g
                where g.empresa_id = en.empresa_id
            ), '[]'),
            'infracciones', coalesce((
                select json_agg(i.id) from infracciones_recientes i
                where i.empresa_id = en.empresa_id
            ), '[]')
        )), '[]')
        from encargados en
    ),
    'funcionarios', (
        select coalesce(json_agg(u.id), '[]')
        from funcionarios f join usuarios u on u.id = f.usuario_id
        where u.fecha_baja is null
    ),
    'administradores', (
        select coalesce(json_agg(u.id), '[]')
        from administradores a join usuarios u on u.id = a.usuario_id
        where u.fecha_baja is null
    ),
    'permisos', (
        select coalesce(json_agg(json_build_object('numero', p.numero, 'codigo', p.codigo)), '[]')
        from (
            select e.numero, p.codigo_validacion as codigo
            from permisos p join empresas e on e.id = p.empresa_id
            order by random()
            limit 500
        ) p
    ),
    'infracciones', (
        select coalesce(json_agg(i.id), '[]')
        from (select id from infracciones order by random() limit 500) i
    ),
    'guias', (
        select coalesce(json_agg(g.id), '[]')
        from (select id from guias order by random() limit 500) g
    ),
    'empresas', (
        select coalesce(json_agg(e.id), '[]')
        from (select id from empresas where fecha_baja is null order by random() limit 500) e
    )
);

-- Una empresa puede tener varios permisos, vigentes al mismo tiempo. El codigo
-- identifica al permiso dentro de la empresa en la validacion publica, que lo
-- compara sin mayusculas ni espacios en los extremos: no se repite en la
-- empresa. El indice tambien sirve para buscar los permisos de una empresa.
alter table permisos drop constraint permisos_empresa_id_key;
create unique index permisos_empresa_codigo_key
  on permisos (empresa_id, upper(btrim(codigo_validacion)));

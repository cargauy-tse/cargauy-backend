-- Un funcionario puede dar de alta al encargado de una empresa solo con su
-- cedula (caso de uso 3.4.8): los datos salen de la PDI, que no informa el
-- correo. Queda null hasta su primera autenticacion con gub.uy. El indice
-- unique de Postgres admite varios null.
alter table usuarios alter column email drop not null;

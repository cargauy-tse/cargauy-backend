-- Tickets de un solo uso del login movil con gub.uy: el callback deja uno y la
-- app lo canjea por el JWT junto con su verifier. El id es el hash del ticket.
create table tickets_login_movil (
    id varchar(64) not null,
    usuario_id uuid not null,
    rol varchar(255) not null check ((rol in ('ADMINISTRADOR','AUTORIDAD','CHOFER','ENCARGADO_EMPRESA','FUNCIONARIO'))),
    challenge varchar(64) not null,
    expira timestamp(6) with time zone not null,
    primary key (id)
);
alter table tickets_login_movil add constraint tickets_login_movil_usuario_fk foreign key (usuario_id) references usuarios on delete cascade;

-- Limpieza periodica de los vencidos
create index tickets_login_movil_expira_idx on tickets_login_movil (expira);

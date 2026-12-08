#!/bin/bash
# Uso: seed-employees.sh <companyId de A>
# No existe endpoint de alta de empleados (B15): se insertan por SQL, como en la auditoría v4.
psql -h ${PGHOST:-/tmp} -p ${PGPORT:-55434} -U postgres -d ${PGDATABASE:-siierp_b5} -v ON_ERROR_STOP=1 <<SQL
insert into public.pay_employees (rut, full_name, afp, base_salary, company_id, health_system, health_percentage, family_loads, contract_type, hire_date, gender, weekly_hours, created_at)
values ('15111111-1','Pedro Rojas','CAPITAL',600000,'$1','FONASA',7,0,'INDEFINIDO','2024-03-01','M',42,now()),
       ('16222222-2','Ana Soto','CAPITAL',1200000,'$1','FONASA',7,0,'INDEFINIDO','2023-06-01','F',42,now());
SQL

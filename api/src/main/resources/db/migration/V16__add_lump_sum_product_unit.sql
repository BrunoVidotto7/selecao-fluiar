alter table products drop constraint products_unit_check;
alter table products add constraint products_unit_check check (unit in ('UNIT', 'SQUARE_METER', 'LUMP_SUM'));

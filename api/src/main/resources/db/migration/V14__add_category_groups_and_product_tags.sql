alter table product_categories
    add column category_group varchar(20);

update product_categories
set category_group = 'CIVIL'
where name_key in (
    'pedras',
    'loucas e metais',
    'vidros e espelhos',
    'esquadrias',
    'pisos, revestimentos e rodapes',
    'eletrica',
    'hidraulica',
    'luminotecnica',
    'climatizacao',
    'acessibilidade',
    'forros',
    'acustica',
    'tintas e texturas'
);

update product_categories
set category_group = 'AMBIENTACAO'
where category_group is null;

alter table product_categories
    alter column category_group set not null,
    add constraint ck_product_categories_group check (category_group in ('CIVIL', 'AMBIENTACAO')),
    drop constraint uk_product_categories_office_key,
    add constraint uk_product_categories_office_group_key unique (office_id, category_group, name_key);

insert into product_categories (id, office_id, category_group, name, name_key, created_at, updated_at)
select gen_random_uuid(), o.id, c.category_group, c.name, c.name_key, now(), now()
from offices o
cross join (values
    ('CIVIL', 'Climatização', 'climatizacao'),
    ('CIVIL', 'Outros', 'outros'),
    ('AMBIENTACAO', 'Iluminação decorativa', 'iluminacao decorativa'),
    ('AMBIENTACAO', 'Outros', 'outros')
) as c (category_group, name, name_key)
on conflict (office_id, category_group, name_key) do nothing;

-- name_key must equal ProductCategory.keyOf(name): lowercase, no accents, single spaces.
create or replace function seed_product_categories(p_office uuid) returns void
language sql as $$
    insert into product_categories (id, office_id, category_group, name, name_key, created_at, updated_at)
    select gen_random_uuid(), p_office, c.category_group, c.name, c.name_key, now(), now()
    from (values
        ('CIVIL', 'Pedras', 'pedras'),
        ('CIVIL', 'Louças e metais', 'loucas e metais'),
        ('CIVIL', 'Vidros e espelhos', 'vidros e espelhos'),
        ('CIVIL', 'Esquadrias', 'esquadrias'),
        ('CIVIL', 'Pisos, revestimentos e rodapés', 'pisos, revestimentos e rodapes'),
        ('CIVIL', 'Elétrica', 'eletrica'),
        ('CIVIL', 'Hidráulica', 'hidraulica'),
        ('CIVIL', 'Luminotécnica', 'luminotecnica'),
        ('CIVIL', 'Climatização', 'climatizacao'),
        ('CIVIL', 'Acessibilidade', 'acessibilidade'),
        ('CIVIL', 'Forros', 'forros'),
        ('CIVIL', 'Acústica', 'acustica'),
        ('CIVIL', 'Tintas e texturas', 'tintas e texturas'),
        ('CIVIL', 'Outros', 'outros'),
        ('AMBIENTACAO', 'Marcenaria', 'marcenaria'),
        ('AMBIENTACAO', 'Mobiliário solto', 'mobiliario solto'),
        ('AMBIENTACAO', 'Eletrodomésticos', 'eletrodomesticos'),
        ('AMBIENTACAO', 'Equipamentos', 'equipamentos'),
        ('AMBIENTACAO', 'Iluminação decorativa', 'iluminacao decorativa'),
        ('AMBIENTACAO', 'Adornos', 'adornos'),
        ('AMBIENTACAO', 'Têxteis', 'texteis'),
        ('AMBIENTACAO', 'Outros', 'outros')
    ) as c (category_group, name, name_key)
    on conflict (office_id, category_group, name_key) do nothing
$$;

create table product_tags (
    id         uuid primary key,
    office_id  uuid         not null references offices (id) on delete cascade,
    name       varchar(60)  not null,
    name_key   varchar(60)  not null,
    deleted_at timestamptz,
    created_at timestamptz  not null,
    updated_at timestamptz  not null,
    constraint uk_product_tags_office_key unique (office_id, name_key)
);

create table product_tag_assignments (
    product_id uuid not null references products (id) on delete cascade,
    tag_id     uuid not null references product_tags (id),
    primary key (product_id, tag_id)
);

create index ix_product_tag_assignments_tag_id on product_tag_assignments (tag_id);

-- name_key must equal ProductCategory.keyOf(name): lowercase, no accents, single spaces.
create function seed_product_tags(p_office uuid) returns void
language sql as $$
    insert into product_tags (id, office_id, name, name_key, created_at, updated_at)
    select gen_random_uuid(), p_office, t.name, t.name_key, now(), now()
    from (values
        ('Material', 'material'),
        ('Insumo', 'insumo'),
        ('Frete', 'frete'),
        ('Mão de obra', 'mao de obra')
    ) as t (name, name_key)
    on conflict (office_id, name_key) do nothing
$$;

select seed_product_tags(id) from offices;

create function seed_product_tags_for_new_office() returns trigger
language plpgsql as $$
begin
    perform seed_product_tags(new.id);
    return new;
end
$$;

create trigger trg_offices_seed_product_tags
    after insert on offices
    for each row execute function seed_product_tags_for_new_office();

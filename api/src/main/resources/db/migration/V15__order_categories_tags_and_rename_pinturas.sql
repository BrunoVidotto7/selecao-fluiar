update product_categories c
set name = 'Pinturas e texturas',
    name_key = 'pinturas e texturas',
    updated_at = now()
where c.category_group = 'CIVIL'
  and c.name_key = 'tintas e texturas'
  and not exists (
      select 1
      from product_categories existing
      where existing.office_id = c.office_id
        and existing.category_group = 'CIVIL'
        and existing.name_key = 'pinturas e texturas'
  );

alter table product_categories
    add column display_order integer not null default 500;

alter table product_tags
    add column display_order integer not null default 500;

update product_categories c
set display_order = v.display_order
from (values
    ('CIVIL', 'hidraulica', 1),
    ('CIVIL', 'eletrica', 2),
    ('CIVIL', 'climatizacao', 3),
    ('CIVIL', 'pisos, revestimentos e rodapes', 4),
    ('CIVIL', 'esquadrias', 5),
    ('CIVIL', 'forros', 6),
    ('CIVIL', 'pedras', 7),
    ('CIVIL', 'loucas e metais', 8),
    ('CIVIL', 'pinturas e texturas', 9),
    ('CIVIL', 'vidros e espelhos', 10),
    ('CIVIL', 'luminotecnica', 11),
    ('CIVIL', 'acustica', 12),
    ('CIVIL', 'acessibilidade', 13),
    ('CIVIL', 'outros', 1000),
    ('AMBIENTACAO', 'marcenaria', 1),
    ('AMBIENTACAO', 'eletrodomesticos', 2),
    ('AMBIENTACAO', 'equipamentos', 3),
    ('AMBIENTACAO', 'iluminacao decorativa', 4),
    ('AMBIENTACAO', 'mobiliario solto', 5),
    ('AMBIENTACAO', 'texteis', 6),
    ('AMBIENTACAO', 'adornos', 7),
    ('AMBIENTACAO', 'outros', 1000)
) as v (category_group, name_key, display_order)
where c.category_group = v.category_group
  and c.name_key = v.name_key;

update product_tags t
set display_order = v.display_order
from (values
    ('material', 1),
    ('insumo', 2),
    ('frete', 3),
    ('mao de obra', 4)
) as v (name_key, display_order)
where t.name_key = v.name_key;

-- name_key must equal ProductCategory.keyOf(name): lowercase, no accents, single spaces.
create or replace function seed_product_categories(p_office uuid) returns void
language sql as $$
    insert into product_categories (id, office_id, category_group, name, name_key, display_order, created_at, updated_at)
    select gen_random_uuid(), p_office, c.category_group, c.name, c.name_key, c.display_order, now(), now()
    from (values
        ('CIVIL', 'Hidráulica', 'hidraulica', 1),
        ('CIVIL', 'Elétrica', 'eletrica', 2),
        ('CIVIL', 'Climatização', 'climatizacao', 3),
        ('CIVIL', 'Pisos, revestimentos e rodapés', 'pisos, revestimentos e rodapes', 4),
        ('CIVIL', 'Esquadrias', 'esquadrias', 5),
        ('CIVIL', 'Forros', 'forros', 6),
        ('CIVIL', 'Pedras', 'pedras', 7),
        ('CIVIL', 'Louças e metais', 'loucas e metais', 8),
        ('CIVIL', 'Pinturas e texturas', 'pinturas e texturas', 9),
        ('CIVIL', 'Vidros e espelhos', 'vidros e espelhos', 10),
        ('CIVIL', 'Luminotécnica', 'luminotecnica', 11),
        ('CIVIL', 'Acústica', 'acustica', 12),
        ('CIVIL', 'Acessibilidade', 'acessibilidade', 13),
        ('CIVIL', 'Outros', 'outros', 1000),
        ('AMBIENTACAO', 'Marcenaria', 'marcenaria', 1),
        ('AMBIENTACAO', 'Eletrodomésticos', 'eletrodomesticos', 2),
        ('AMBIENTACAO', 'Equipamentos', 'equipamentos', 3),
        ('AMBIENTACAO', 'Iluminação decorativa', 'iluminacao decorativa', 4),
        ('AMBIENTACAO', 'Mobiliário solto', 'mobiliario solto', 5),
        ('AMBIENTACAO', 'Têxteis', 'texteis', 6),
        ('AMBIENTACAO', 'Adornos', 'adornos', 7),
        ('AMBIENTACAO', 'Outros', 'outros', 1000)
    ) as c (category_group, name, name_key, display_order)
    on conflict (office_id, category_group, name_key) do nothing
$$;

-- name_key must equal ProductCategory.keyOf(name): lowercase, no accents, single spaces.
create or replace function seed_product_tags(p_office uuid) returns void
language sql as $$
    insert into product_tags (id, office_id, name, name_key, display_order, created_at, updated_at)
    select gen_random_uuid(), p_office, t.name, t.name_key, t.display_order, now(), now()
    from (values
        ('Material', 'material', 1),
        ('Insumo', 'insumo', 2),
        ('Frete', 'frete', 3),
        ('Mão de obra', 'mao de obra', 4)
    ) as t (name, name_key, display_order)
    on conflict (office_id, name_key) do nothing
$$;

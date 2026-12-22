package br.com.fluiar.selecao.repository;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fluiar.selecao.model.CategoryGroup;
import br.com.fluiar.selecao.model.ProductCategory;
import br.com.fluiar.selecao.support.ApiIntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class ProductCategoryMigrationTest extends ApiIntegrationTest {

    private static final List<String> CIVIL_NAMES = List.of(
            "Hidráulica", "Elétrica", "Climatização", "Pisos, revestimentos e rodapés",
            "Esquadrias", "Forros", "Pedras", "Louças e metais", "Pinturas e texturas",
            "Vidros e espelhos", "Luminotécnica", "Acústica", "Acessibilidade", "Outros");

    private static final List<String> V14_CIVIL_NAMES = CIVIL_NAMES.stream()
            .map(name -> name.equals("Pinturas e texturas") ? "Tintas e texturas" : name)
            .toList();

    private static final List<String> AMBIENTACAO_NAMES = List.of(
            "Marcenaria", "Eletrodomésticos", "Equipamentos", "Iluminação decorativa",
            "Mobiliário solto", "Têxteis", "Adornos", "Outros");

    private static final List<String> DEFAULT_TAG_NAMES = List.of(
            "Material", "Insumo", "Frete", "Mão de obra");

    private static final List<String> V13_CIVIL_NAMES = V14_CIVIL_NAMES.stream()
            .filter(name -> !name.equals("Climatização") && !name.equals("Outros"))
            .toList();

    private static final List<String> V13_AMBIENTACAO_NAMES = AMBIENTACAO_NAMES.stream()
            .filter(name -> !name.equals("Iluminação decorativa") && !name.equals("Outros"))
            .toList();

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void newOfficeGetsTwentyTwoGroupedCategoriesAndFourDefaultTags() {
        var admin = createAdmin("Paula", "paula@example.com");

        var civilNames = jdbc.queryForList(
                "select name from product_categories where office_id = ? and category_group = ? and deleted_at is null order by display_order, name",
                String.class, admin.officeId(), CategoryGroup.CIVIL.name());
        var ambientacaoNames = jdbc.queryForList(
                "select name from product_categories where office_id = ? and category_group = ? and deleted_at is null order by display_order, name",
                String.class, admin.officeId(), CategoryGroup.AMBIENTACAO.name());
        var tagNames = jdbc.queryForList(
                "select name from product_tags where office_id = ? and deleted_at is null order by display_order, name",
                String.class, admin.officeId());

        assertThat(CIVIL_NAMES).hasSize(14);
        assertThat(AMBIENTACAO_NAMES).hasSize(8);
        assertThat(civilNames).containsExactlyElementsOf(CIVIL_NAMES);
        assertThat(ambientacaoNames).containsExactlyElementsOf(AMBIENTACAO_NAMES);
        assertThat(tagNames).containsExactlyElementsOf(DEFAULT_TAG_NAMES);
    }

    @Test
    void seededKeysMatchJavaNormalization() {
        createAdmin("Paula", "paula@example.com");

        var categoryRows = jdbc.queryForList("select name, name_key from product_categories");
        var tagRows = jdbc.queryForList("select name, name_key from product_tags");

        assertThat(categoryRows).hasSize(22);
        for (Map<String, Object> row : categoryRows) {
            assertThat(row.get("name_key")).isEqualTo(ProductCategory.keyOf((String) row.get("name")));
        }
        assertThat(tagRows).hasSize(4);
        for (Map<String, Object> row : tagRows) {
            assertThat(row.get("name_key")).isEqualTo(ProductCategory.keyOf((String) row.get("name")));
        }
    }

    @Test
    void migratingFromV13ClassifiesExistingAndCustomCategoriesSafely() {
        String schema = "migration_v14_check";
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("13").load().migrate();

            UUID office1 = UUID.randomUUID();
            UUID client = UUID.randomUUID();
            UUID list = UUID.randomUUID();
            UUID room = UUID.randomUUID();
            UUID product = UUID.randomUUID();
            UUID office2 = UUID.randomUUID();
            UUID[] oldOutrosIdHolder = new UUID[1];

            // V10's trigger resolves product_categories via search_path, so inserts into the isolated schema need it set.
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                jdbc.execute("set local search_path to " + schema);
                jdbc.update("insert into offices (id, name, created_at, updated_at) values (?, 'Office 1', now(), now())", office1);
                jdbc.update("insert into clients (id, office_id, name, email, phone, created_at, updated_at) values (?, ?, 'Client', 'client@example.com', '31999999999', now(), now())", client, office1);
                jdbc.update("insert into shopping_lists (id, client_id, name, share_token, created_at, updated_at) values (?, ?, 'Home', 'token', now(), now())", list, client);
                jdbc.update("insert into rooms (id, list_id, name, position, created_at) values (?, ?, 'Kitchen', 0, now())", room, list);

                UUID oldOutrosId = jdbc.queryForObject(
                        "select id from product_categories where office_id = ? and name_key = 'outros'",
                        UUID.class, office1);
                oldOutrosIdHolder[0] = oldOutrosId;
                jdbc.update("insert into products (id, room_id, category_id, name, quantity, created_at, updated_at) values (?, ?, ?, 'Chair', 1, now(), now())",
                        product, room, oldOutrosId);
                jdbc.update("insert into product_categories (id, office_id, name, name_key, created_at, updated_at) values (?, ?, 'Paisagismo', 'paisagismo', now(), now())",
                        UUID.randomUUID(), office1);
                jdbc.update("insert into product_categories (id, office_id, name, name_key, created_at, updated_at) values (?, ?, 'Climatização', 'climatizacao', now(), now())",
                        UUID.randomUUID(), office1);

                jdbc.update("insert into offices (id, name, created_at, updated_at) values (?, 'Office 2', now(), now())", office2);
                jdbc.update("update product_categories set deleted_at = now() where office_id = ? and name_key = 'outros'", office2);
            });
            UUID oldOutrosId = oldOutrosIdHolder[0];

            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("14").load().migrate();

            var office1Civil = jdbc.queryForList(
                    "select name from " + schema + ".product_categories where office_id = ? and category_group = 'CIVIL'",
                    String.class, office1);
            var office1Ambientacao = jdbc.queryForList(
                    "select name from " + schema + ".product_categories where office_id = ? and category_group = 'AMBIENTACAO'",
                    String.class, office1);
            assertThat(office1Civil).containsExactlyInAnyOrderElementsOf(V14_CIVIL_NAMES);
            assertThat(office1Civil).containsAll(V13_CIVIL_NAMES).contains("Climatização", "Outros");
            assertThat(office1Ambientacao).containsAll(V13_AMBIENTACAO_NAMES)
                    .contains("Outros", "Paisagismo", "Iluminação decorativa")
                    .hasSize(9);

            var productCategory = jdbc.queryForMap(
                    "select pc.id, pc.category_group, pc.name from " + schema + ".products p join "
                            + schema + ".product_categories pc on pc.id = p.category_id where p.id = ?",
                    product);
            assertThat(productCategory.get("id")).isEqualTo(oldOutrosId);
            assertThat(productCategory.get("category_group")).isEqualTo("AMBIENTACAO");
            assertThat(productCategory.get("name")).isEqualTo("Outros");

            var office1Tags = jdbc.queryForList(
                    "select name from " + schema + ".product_tags where office_id = ?", String.class, office1);
            assertThat(office1Tags).containsExactlyInAnyOrderElementsOf(DEFAULT_TAG_NAMES);

            var office2CivilOutros = jdbc.queryForMap(
                    "select name, deleted_at from " + schema + ".product_categories where office_id = ? and category_group = 'CIVIL' and name_key = 'outros'",
                    office2);
            var office2AmbientacaoOutros = jdbc.queryForMap(
                    "select name, deleted_at from " + schema + ".product_categories where office_id = ? and category_group = 'AMBIENTACAO' and name_key = 'outros'",
                    office2);
            var office2Tags = jdbc.queryForList(
                    "select name from " + schema + ".product_tags where office_id = ?", String.class, office2);
            assertThat(office2CivilOutros.get("name")).isEqualTo("Outros");
            assertThat(office2CivilOutros.get("deleted_at")).isNull();
            assertThat(office2AmbientacaoOutros.get("name")).isEqualTo("Outros");
            assertThat(office2AmbientacaoOutros.get("deleted_at")).isNotNull();
            assertThat(office2Tags).containsExactlyInAnyOrderElementsOf(DEFAULT_TAG_NAMES);
        } finally {
            jdbc.execute("drop schema if exists " + schema + " cascade");
        }
    }

    @Test
    void migratingFromV14RenamesPinturasAssignsDisplayOrderAndHandlesConflict() {
        String schema = "migration_v15_check";
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("14").load().migrate();

            UUID office1 = UUID.randomUUID();
            UUID office2 = UUID.randomUUID();
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                jdbc.execute("set local search_path to " + schema);
                jdbc.update("insert into offices (id, name, created_at, updated_at) values (?, 'Office 1', now(), now())", office1);
                jdbc.update("insert into product_categories (id, office_id, category_group, name, name_key, created_at, updated_at) "
                        + "values (?, ?, 'CIVIL', 'Paisagismo', 'paisagismo', now(), now())", UUID.randomUUID(), office1);
                jdbc.update("insert into product_tags (id, office_id, name, name_key, created_at, updated_at) "
                        + "values (?, ?, 'Urgente', 'urgente', now(), now())", UUID.randomUUID(), office1);

                jdbc.update("insert into offices (id, name, created_at, updated_at) values (?, 'Office 2', now(), now())", office2);
                jdbc.update("insert into product_categories (id, office_id, category_group, name, name_key, created_at, updated_at) "
                        + "values (?, ?, 'CIVIL', 'Pinturas e texturas', 'pinturas e texturas', now(), now())", UUID.randomUUID(), office2);
            });

            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("15").load().migrate();

            var office1Civil = jdbc.queryForList(
                    "select name from " + schema + ".product_categories where office_id = ? and category_group = 'CIVIL' order by display_order, name",
                    String.class, office1);
            var office1Ambientacao = jdbc.queryForList(
                    "select name from " + schema + ".product_categories where office_id = ? and category_group = 'AMBIENTACAO' order by display_order, name",
                    String.class, office1);
            var office1Tags = jdbc.queryForList(
                    "select name from " + schema + ".product_tags where office_id = ? order by display_order, name",
                    String.class, office1);

            assertThat(office1Civil).containsExactly(
                    "Hidráulica", "Elétrica", "Climatização", "Pisos, revestimentos e rodapés",
                    "Esquadrias", "Forros", "Pedras", "Louças e metais", "Pinturas e texturas",
                    "Vidros e espelhos", "Luminotécnica", "Acústica", "Acessibilidade",
                    "Paisagismo", "Outros");
            assertThat(jdbc.queryForObject(
                    "select display_order from " + schema + ".product_categories where office_id = ? and category_group = 'CIVIL' and name_key = 'paisagismo'",
                    Integer.class, office1)).isEqualTo(500);
            assertThat(jdbc.queryForObject(
                    "select display_order from " + schema + ".product_categories where office_id = ? and category_group = 'CIVIL' and name_key = 'outros'",
                    Integer.class, office1)).isEqualTo(1000);
            assertThat(office1Ambientacao).containsExactlyElementsOf(AMBIENTACAO_NAMES);
            assertThat(office1Tags).containsExactly("Material", "Insumo", "Frete", "Mão de obra", "Urgente");
            assertThat(jdbc.queryForObject(
                    "select display_order from " + schema + ".product_tags where office_id = ? and name_key = 'urgente'",
                    Integer.class, office1)).isEqualTo(500);

            assertThat(jdbc.queryForObject(
                    "select display_order from " + schema + ".product_categories where office_id = ? and category_group = 'CIVIL' and name_key = 'pinturas e texturas'",
                    Integer.class, office2)).isEqualTo(9);
            assertThat(jdbc.queryForObject(
                    "select name from " + schema + ".product_categories where office_id = ? and category_group = 'CIVIL' and name_key = 'tintas e texturas'",
                    String.class, office2)).isEqualTo("Tintas e texturas");
        } finally {
            jdbc.execute("drop schema if exists " + schema + " cascade");
        }
    }

    @Test
    void existingProductsMoveToOutros() {
        String schema = "migration_check";
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("9").load().migrate();
            UUID office = UUID.randomUUID();
            UUID client = UUID.randomUUID();
            UUID list = UUID.randomUUID();
            UUID room = UUID.randomUUID();
            UUID product = UUID.randomUUID();
            jdbc.update("insert into " + schema + ".offices (id, name, created_at, updated_at) values (?, 'Office', now(), now())", office);
            jdbc.update("insert into " + schema + ".clients (id, office_id, name, email, phone, created_at, updated_at) values (?, ?, 'Client', 'client@example.com', '31999999999', now(), now())", client, office);
            jdbc.update("insert into " + schema + ".shopping_lists (id, client_id, name, share_token, created_at, updated_at) values (?, ?, 'Home', 'token', now(), now())", list, client);
            jdbc.update("insert into " + schema + ".rooms (id, list_id, name, position, created_at) values (?, ?, 'Kitchen', 0, now())", room, list);
            jdbc.update("insert into " + schema + ".products (id, room_id, name, quantity, created_at, updated_at) values (?, ?, 'Chair', 1, now(), now())", product, room);

            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("10").load().migrate();

            String categoryName = jdbc.queryForObject("select pc.name from " + schema + ".products p join "
                    + schema + ".product_categories pc on pc.id = p.category_id and pc.office_id = ? where p.id = ?",
                    String.class, office, product);
            assertThat(categoryName).isEqualTo(ProductCategory.DEFAULT_NAME);
            assertThat(jdbc.queryForObject("select is_nullable from information_schema.columns where table_schema = ? "
                    + "and table_name = 'products' and column_name = 'category_id'", String.class, schema))
                    .isEqualTo("NO");
        } finally {
            jdbc.execute("drop schema if exists " + schema + " cascade");
        }
    }
}

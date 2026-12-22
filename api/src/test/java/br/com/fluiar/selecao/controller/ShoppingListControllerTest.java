package br.com.fluiar.selecao.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.BIG_DECIMAL;

import br.com.fluiar.selecao.model.CategoryGroup;
import br.com.fluiar.selecao.model.Product;
import br.com.fluiar.selecao.model.ProductImage;
import br.com.fluiar.selecao.model.ProductLink;
import br.com.fluiar.selecao.model.ProductUnit;
import br.com.fluiar.selecao.model.Room;
import br.com.fluiar.selecao.repository.ProductImageRepository;
import br.com.fluiar.selecao.repository.ProductRepository;
import br.com.fluiar.selecao.repository.RoomRepository;
import br.com.fluiar.selecao.repository.ShoppingListRepository;
import br.com.fluiar.selecao.service.ShoppingListService;
import br.com.fluiar.selecao.support.ApiIntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class ShoppingListControllerTest extends ApiIntegrationTest {

    private static final String PAULA_NAME = "Paula Hooper";
    private static final String PAULA_EMAIL = "paula@fluiar.com.br";
    private static final String MARINA_NAME = "Marina Costa";
    private static final String MARINA_EMAIL = "marina@fluiar.com.br";
    private static final String SERGIO_NAME = "Sérgio Hooper";
    private static final String HELENA_NAME = "Helena Prado";
    private static final String CAMILA_NAME = "Camila Rezende";
    private static final String LIST_NAME = "Lista de compras da casa";
    private static final String LIST_DESCRIPTION = "Itens para a casa nova.";
    private static final String NEW_LIST_NAME = "Lista do apartamento";
    private static final String NEW_LIST_DESCRIPTION = "Itens para o apartamento.";
    private static final String MARINA_LIST_NAME = "Casa de praia";
    private static final String DESCRIPTION_OVER_LIMIT = "a".repeat(501);
    private static final String CLIENT_REQUIRED = "Escolha o perfil principal desta lista.";
    private static final int SHARE_TOKEN_LENGTH = 43;
    private static final String KITCHEN = "Cozinha";
    private static final String LAUNDRY = "Lavanderia";
    private static final String MIXER = "Batedeira";
    private static final String CAKE_PAN = "Forma para bolo";
    private static final String STORAGE_BOX = "Caixa organizadora";
    private static final String MIXER_NOTES = "Cor branca";
    private static final String MIXER_STORE_LINK = "https://loja.example/batedeira";
    private static final String MIXER_STORE_NOTE = "Menor preço";
    private static final String MIXER_OTHER_LINK = "https://outra-loja.example/batedeira";
    private static final String STORE_LINK = "https://loja.example/produto";
    private static final String IMAGE_CONTENT_TYPE = "image/png";
    private static final byte[] IMAGE_BYTES = {1, 2, 3};
    private static final Instant OLDER_UPDATE = Instant.parse("2020-01-01T00:00:00Z");
    private static final String LOCK_LISTS = "select id from shopping_lists for update";

    @Autowired
    private ShoppingListService shoppingListService;

    @Autowired
    private ShoppingListRepository shoppingListRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductImageRepository productImageRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void listGetReturnsClientChangesWithoutConsumingThem() {
        var admin = createAdmin("Ana", "ana@example.com");
        var second = createAdminInOffice(admin, "Beatriz", "bea@example.com");
        var client = createClient(admin, "Cliente");
        var owner = createClientAccount(admin, client, "client-login@example.com");
        var list = createList(admin, client, "Casa");
        var product = createProduct(admin, list, createRoom(admin, list, "Sala"), "Sofá");
        var write = mvc.patch().uri("/api/client/lists/{list}/products/{product}", list, product)
                .header(HttpHeaders.AUTHORIZATION, bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bought\":true}").exchange();
        assertThat(write).hasStatus(HttpStatus.OK);
        for (var reader : List.of(admin, admin, second)) {
            var result = mvc.get().uri("/api/lists/{id}", list).header(HttpHeaders.AUTHORIZATION, bearer(reader)).exchange();
            assertThat(result).bodyJson().extractingPath("$.clientChanges.observedRevision").isEqualTo(1);
            assertThat(readJson(result, "$.clientChanges.products[0].productId")).isEqualTo(product.toString());
            assertThat(result).bodyJson().extractingPath("$.clientChanges.products[0].purchase.value").isEqualTo(true);
            assertThat(result).bodyJson().doesNotHavePath("$.clientChanges.products[0].notes");
        }
    }

    @Test
    void createListForClient() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID clientId = createClient(paula, SERGIO_NAME);

        var result = requestCreate(paula,
                Map.of("name", LIST_NAME, "description", LIST_DESCRIPTION, "clientId", clientId, "members", List.of()));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.clientName").isEqualTo(SERGIO_NAME);
        assertThat(result).bodyJson().extractingPath("$.shareToken").asString().hasSize(SHARE_TOKEN_LENGTH);
        assertThat(result).bodyJson().extractingPath("$.rooms").asArray().isEmpty();
        assertThat(result).bodyJson().extractingPath("$.stats.totalProducts").isEqualTo(0);
        assertThat(result).bodyJson().extractingPath("$.updatedAt").asString().isNotBlank();
    }

    @Test
    void createListRequiresClient() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);

        var result = requestCreate(paula, Map.of("name", LIST_NAME, "description", LIST_DESCRIPTION));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors.clientId").isEqualTo(CLIENT_REQUIRED);
    }

    @Test
    void createListRejectsClientOfAnotherOffice() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        var marina = createAdmin(MARINA_NAME, MARINA_EMAIL);
        UUID marinaClientId = createClient(marina, CAMILA_NAME);

        var result = requestCreate(paula,
                Map.of("name", LIST_NAME, "description", LIST_DESCRIPTION, "clientId", marinaClientId, "members", List.of()));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors.clientId").isEqualTo(CLIENT_REQUIRED);
    }

    @Test
    void createListReportsInvalidFields() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID clientId = createClient(paula, SERGIO_NAME);

        var result = requestCreate(paula,
                Map.of("name", "", "description", DESCRIPTION_OVER_LIMIT, "clientId", clientId));

        assertReportsInvalidListFields(result);
    }

    @Test
    void createListTrimsTheNameAndDropsABlankDescription() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID clientId = createClient(paula, SERGIO_NAME);

        var result = requestCreate(paula,
                Map.of("name", "  " + LIST_NAME + " ", "description", "   ", "clientId", clientId, "members", List.of()));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.name").isEqualTo(LIST_NAME);
        assertThat(result).bodyJson().extractingPath("$.description").isNull();
    }

    @Test
    void listListsReturnsSummaries() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        createList(paula, createClient(paula, SERGIO_NAME), LIST_NAME);

        var result = requestLists(paula);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$[0].clientName").isEqualTo(SERGIO_NAME);
        assertThat(result).bodyJson().extractingPath("$[0].totalProducts").isEqualTo(0);
        assertThat(result).bodyJson().extractingPath("$[0].completed").isEqualTo(false);
    }

    @Test
    void listListsShowsOnlyOwnOfficeLists() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        var marina = createAdmin(MARINA_NAME, MARINA_EMAIL);
        createList(paula, createClient(paula, SERGIO_NAME), LIST_NAME);
        createList(marina, createClient(marina, CAMILA_NAME), MARINA_LIST_NAME);

        var result = requestLists(paula);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$[*].name").asArray().containsExactly(LIST_NAME);
    }

    @Test
    void clientShowsItsLists() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID clientId = createClient(paula, SERGIO_NAME);
        createList(paula, clientId, LIST_NAME);

        var client = mvc.get().uri("/api/clients/{id}", clientId)
                .header(HttpHeaders.AUTHORIZATION, bearer(paula))
                .exchange();
        var clients = mvc.get().uri("/api/clients").header(HttpHeaders.AUTHORIZATION, bearer(paula)).exchange();

        assertThat(client).hasStatus(HttpStatus.OK);
        assertThat(client).bodyJson().extractingPath("$.lists").asArray().hasSize(1);
        assertThat(clients).hasStatus(HttpStatus.OK);
        assertThat(clients).bodyJson().extractingPath("$[0].listCount").isEqualTo(1);
    }

    /** Lavanderia is stored first, so the order of the response comes from the positions. */
    @Test
    void getListShowsRoomsProductsAndStats() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID listId = createList(paula, createClient(paula, SERGIO_NAME), LIST_NAME);
        Room laundry = storeRoom(listId, LAUNDRY, 1);
        Room kitchen = storeRoom(listId, KITCHEN, 0);
        Product mixer = productRepository.save(new Product(kitchen, defaultCategory(paula.officeId()), MIXER, BigDecimal.ONE, ProductUnit.UNIT, new BigDecimal("459.00"), MIXER_NOTES,
                false, List.of(new ProductLink(MIXER_STORE_LINK, MIXER_STORE_NOTE),
                        new ProductLink(MIXER_OTHER_LINK, null))));
        productRepository.save(new Product(kitchen, defaultCategory(paula.officeId()), CAKE_PAN, new BigDecimal("2"), ProductUnit.UNIT, new BigDecimal("39.90"), null, true, List.of()));
        productRepository.save(new Product(laundry, defaultCategory(paula.officeId()), STORAGE_BOX, new BigDecimal("3"), ProductUnit.UNIT, null, null, false, List.of()));

        var result = requestList(paula, listId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.rooms[*].name").asArray().containsExactly(KITCHEN, LAUNDRY);
        assertThat(result).bodyJson().extractingPath("$.rooms[*].position").asArray().containsExactly(0, 1);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].id").isEqualTo(kitchen.getId().toString());
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[*].name").asArray()
                .containsExactly(MIXER, CAKE_PAN);

        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].id").isEqualTo(mixer.getId().toString());
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].roomId")
                .isEqualTo(kitchen.getId().toString());
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].quantity").convertTo(BIG_DECIMAL).isEqualByComparingTo("1");
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].unitPrice").convertTo(BIG_DECIMAL)
                .isEqualByComparingTo("459.00");
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].notes").isEqualTo(MIXER_NOTES);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].bought").isEqualTo(false);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].imageUrl").isNull();
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].links[*].url").asArray()
                .containsExactly(MIXER_STORE_LINK, MIXER_OTHER_LINK);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].links[0].note")
                .isEqualTo(MIXER_STORE_NOTE);

        assertThat(result).bodyJson().extractingPath("$.stats.totalProducts").isEqualTo(3);
        assertThat(result).bodyJson().extractingPath("$.stats.boughtProducts").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.stats.pendingProducts").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.stats.estimatedTotal").convertTo(BIG_DECIMAL)
                .isEqualByComparingTo("538.80");
        assertThat(result).bodyJson().extractingPath("$.stats.remainingTotal").convertTo(BIG_DECIMAL)
                .isEqualByComparingTo("459.00");
    }

    @Test
    void getListOrdersRoomProductsByGroupCategoryDisplayOrderAndCreationOrder() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID listId = createList(paula, createClient(paula, SERGIO_NAME), LIST_NAME);
        UUID kitchenId = createRoom(paula, listId, KITCHEN);
        UUID customCategoryId = createCategory(paula, CategoryGroup.CIVIL, "Alvenaria");
        UUID hydraulicId = categoryId(paula, CategoryGroup.CIVIL, "Hidráulica");
        UUID electricalId = categoryId(paula, CategoryGroup.CIVIL, "Elétrica");
        UUID ceilingsId = categoryId(paula, CategoryGroup.CIVIL, "Forros");
        UUID civilOthersId = categoryId(paula, CategoryGroup.CIVIL, "Outros");
        UUID joineryId = categoryId(paula, CategoryGroup.AMBIENTACAO, "Marcenaria");
        UUID looseFurnitureId = categoryId(paula, CategoryGroup.AMBIENTACAO, "Mobiliário solto");

        UUID cabinetId = createProductInCategory(paula, listId, kitchenId, joineryId, "Armário");
        createProductInCategory(paula, listId, kitchenId, electricalId, "Tomada 1");
        createProductInCategory(paula, listId, kitchenId, hydraulicId, "Pia");
        createProductInCategory(paula, listId, kitchenId, looseFurnitureId, "Sofá");
        createProductInCategory(paula, listId, kitchenId, electricalId, "Tomada 2");
        createProductInCategory(paula, listId, kitchenId, civilOthersId, "Item Extra");
        createProductInCategory(paula, listId, kitchenId, customCategoryId, "Item Custom");
        createProductInCategory(paula, listId, kitchenId, ceilingsId, "Item Removido");
        jdbc.update("update product_categories set deleted_at = now() where id = ?", ceilingsId);

        var result = requestList(paula, listId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[*].name").asArray()
                .containsExactly("Pia", "Tomada 1", "Tomada 2", "Item Removido", "Item Custom", "Item Extra",
                        "Armário", "Sofá");

        var move = mvc.put().uri("/api/products/{id}", cabinetId)
                .header(HttpHeaders.AUTHORIZATION, bearer(paula))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("roomId", kitchenId, "categoryId", hydraulicId, "name", "Armário", "quantity", 1)))
                .exchange();
        assertThat(move).hasStatus(HttpStatus.OK);

        var updated = requestList(paula, listId);

        assertThat(updated).hasStatus(HttpStatus.OK);
        assertThat(updated).bodyJson().extractingPath("$.rooms[0].products[*].name").asArray()
                .containsExactly("Armário", "Pia", "Tomada 1", "Tomada 2", "Item Removido", "Item Custom",
                        "Item Extra", "Sofá");
    }

    private UUID createCategory(TestSession session, CategoryGroup group, String name) {
        var result = mvc.post().uri("/api/office/categories")
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("group", group.name(), "name", name)))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return UUID.fromString(readJson(result, "$.id"));
    }

    private UUID createProductInCategory(
            TestSession session, UUID listId, UUID roomId, UUID categoryId, String name) {
        var result = mvc.post().uri("/api/lists/{listId}/products", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("roomId", roomId, "categoryId", categoryId, "name", name, "quantity", 1)))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return UUID.fromString(readJson(result, "$.id"));
    }

    @Test
    void getListShowsTheProductImageUrl() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID listId = createList(paula, createClient(paula, SERGIO_NAME), LIST_NAME);
        Product mixer = productRepository.save(
                new Product(storeRoom(listId, KITCHEN, 0), defaultCategory(paula.officeId()), MIXER, BigDecimal.ONE, ProductUnit.UNIT, null, null, false, List.of()));
        UUID imageId = productImageRepository.save(new ProductImage(mixer.getId(), IMAGE_CONTENT_TYPE, IMAGE_BYTES))
                .getId();

        var result = requestList(paula, listId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].imageUrl")
                .isEqualTo("/api/images/" + imageId);
    }

    /** Loading the products and links of one room or product at a time would add statements for each of them. */
    @Test
    void getListStatementCountDoesNotGrowWithRoomsAndProducts() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID clientId = createClient(paula, SERGIO_NAME);
        UUID smallListId = createList(paula, clientId, LIST_NAME);
        var category = defaultCategory(paula.officeId());
        storeProductWithLink(storeRoom(smallListId, KITCHEN, 0), category, MIXER);
        UUID largeListId = createList(paula, clientId, NEW_LIST_NAME);
        Room kitchen = storeRoom(largeListId, KITCHEN, 0);
        Room laundry = storeRoom(largeListId, LAUNDRY, 1);
        storeProductWithLink(kitchen, category, MIXER);
        storeProductWithLink(kitchen, category, CAKE_PAN);
        storeProductWithLink(laundry, category, STORAGE_BOX);

        long smallListStatements = statementsToGet(paula, smallListId);
        long largeListStatements = statementsToGet(paula, largeListId);

        assertThat(largeListStatements).isEqualTo(smallListStatements);
    }

    @Test
    void updateListCanMoveToAnotherClient() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID listId = createList(paula, createClient(paula, SERGIO_NAME), LIST_NAME);
        UUID helenaId = createClient(paula, HELENA_NAME);

        var result = requestUpdate(paula, listId, Map.of("name", LIST_NAME, "clientId", helenaId, "members", List.of()));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.clientId").isEqualTo(helenaId.toString());
        assertThat(result).bodyJson().extractingPath("$.clientName").isEqualTo(HELENA_NAME);
    }

    @Test
    void updateListChangesNameAndDescription() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID clientId = createClient(paula, SERGIO_NAME);
        UUID listId = createList(paula, clientId, LIST_NAME);
        storeUpdatedAt(listId, OLDER_UPDATE);

        var result = requestUpdate(paula, listId,
                Map.of("name", NEW_LIST_NAME, "description", NEW_LIST_DESCRIPTION, "clientId", clientId, "members", List.of()));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(Instant.parse(readJson(result, "$.updatedAt"))).isAfter(OLDER_UPDATE);
        var list = requestList(paula, listId);
        assertThat(list).hasStatus(HttpStatus.OK);
        assertThat(list).bodyJson().extractingPath("$.name").isEqualTo(NEW_LIST_NAME);
        assertThat(list).bodyJson().extractingPath("$.description").isEqualTo(NEW_LIST_DESCRIPTION);
    }

    @Test
    void updateListReportsInvalidFields() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID clientId = createClient(paula, SERGIO_NAME);
        UUID listId = createList(paula, clientId, LIST_NAME);

        var result = requestUpdate(paula, listId,
                Map.of("name", "", "description", DESCRIPTION_OVER_LIMIT, "clientId", clientId));

        assertReportsInvalidListFields(result);
    }

    @Test
    void deleteListRemovesIt() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID listId = createList(paula, createClient(paula, SERGIO_NAME), LIST_NAME);

        var result = requestDelete(paula, listId);

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(requestList(paula, listId)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void listOfAnotherOfficeIsNotFound() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        var marina = createAdmin(MARINA_NAME, MARINA_EMAIL);
        UUID listId = createList(paula, createClient(paula, SERGIO_NAME), LIST_NAME);
        UUID marinaClientId = createClient(marina, CAMILA_NAME);

        assertThat(requestList(marina, listId)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(requestUpdate(marina, listId, Map.of("name", MARINA_LIST_NAME, "clientId", marinaClientId, "members", List.of())))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(requestDelete(marina, listId)).hasStatus(HttpStatus.NOT_FOUND);

        var list = requestList(paula, listId);
        assertThat(list).hasStatus(HttpStatus.OK);
        assertThat(list).bodyJson().extractingPath("$.name").isEqualTo(LIST_NAME);
    }

    /** Both deletes wait for another transaction's lock on the list, so they reach the delete together. */
    @Test
    void overlappingDeletesOfTheSameListDeleteItOnce() throws Exception {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID listId = createList(paula, createClient(paula, SERGIO_NAME), LIST_NAME);

        var results = requestsDuringConcurrentTransaction(() -> jdbc.queryForList(LOCK_LISTS), List.of(
                () -> requestDelete(paula, listId),
                () -> requestDelete(paula, listId)));

        assertThat(statusesOf(results)).containsExactlyInAnyOrder(HttpStatus.NO_CONTENT, HttpStatus.NOT_FOUND);
        assertThat(requestList(paula, listId)).hasStatus(HttpStatus.NOT_FOUND);
    }

    /**
     * Another transaction deletes the list and commits only while the PUT waits for the list row, so the PUT finds the
     * list gone.
     */
    @Test
    void updateOfAListDeletedMeanwhileIsNotFound() throws Exception {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID clientId = createClient(paula, SERGIO_NAME);
        UUID listId = createList(paula, clientId, LIST_NAME);

        var results = requestsDuringConcurrentTransaction(
                () -> shoppingListService.delete(paula.officeId(), listId),
                List.of(() -> requestUpdate(paula, listId, Map.of("name", NEW_LIST_NAME, "clientId", clientId, "members", List.of()))));

        assertThat(statusesOf(results)).containsExactly(HttpStatus.NOT_FOUND);
        assertThat(requestList(paula, listId)).hasStatus(HttpStatus.NOT_FOUND);
    }

    private void assertReportsInvalidListFields(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors.name").isEqualTo("Preencha este campo.");
        assertThat(result).bodyJson().extractingPath("$.errors.description")
                .isEqualTo("Use no máximo 500 caracteres.");
    }

    /** The rooms and products endpoints come later, so the tests store them with the repositories. */
    private Room storeRoom(UUID listId, String name, int position) {
        return roomRepository.save(new Room(shoppingListRepository.findById(listId).orElseThrow(), name, position));
    }

    private void storeProductWithLink(Room room, br.com.fluiar.selecao.model.ProductCategory category, String name) {
        productRepository.save(
                new Product(room, category, name, BigDecimal.ONE, ProductUnit.UNIT, null, null, false, List.of(new ProductLink(STORE_LINK, null))));
    }

    /** Stores a known past update time, so any later write by Hibernate is certainly newer, without waiting. */
    private void storeUpdatedAt(UUID listId, Instant updatedAt) {
        jdbc.update("update shopping_lists set updated_at = ? where id = ?",
                OffsetDateTime.ofInstant(updatedAt, ZoneOffset.UTC), listId);
    }

    /** Counts the SQL statements that one GET of the list prepares. */
    private long statementsToGet(TestSession session, UUID listId) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        statistics.setStatisticsEnabled(true);
        try {
            assertThat(requestList(session, listId)).hasStatus(HttpStatus.OK);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void createsListWithMembersAndProjectInfo() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID principal = createClient(paula, SERGIO_NAME);
        UUID helena = createClient(paula, HELENA_NAME);
        UUID camila = createClient(paula, CAMILA_NAME);

        var result = requestCreate(paula, listWithMembers(principal, member(helena, "READER"), member(camila, "EDITOR")));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.members").asArray().hasSize(2);
        assertThat(result).bodyJson().extractingPath("$.members[0].clientName").isEqualTo(CAMILA_NAME);
        assertThat(result).bodyJson().extractingPath("$.members[0].role").isEqualTo("EDITOR");
        assertThat(result).bodyJson().extractingPath("$.members[1].clientId").isEqualTo(helena.toString());
        assertThat(result).bodyJson().extractingPath("$.members[1].role").isEqualTo("READER");
        assertThat(result).bodyJson().extractingPath("$.projectCode").isEqualTo("P-1");
        assertThat(result).bodyJson().extractingPath("$.contract").isEqualTo("Contrato 7");
        assertThat(result).bodyJson().extractingPath("$.contractorName").isEqualTo("Maria");
        assertThat(result).bodyJson().extractingPath("$.siteZipCode").isEqualTo("30140071");
        assertThat(result).bodyJson().extractingPath("$.contractorDocument").isEqualTo("12ABC34501DE35");
        assertThat(result).bodyJson().extractingPath("$.siteAddress").isEqualTo("Rua A, 10");
    }

    @Test
    void updateReplacesMembers() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID principal = createClient(paula, SERGIO_NAME);
        UUID helena = createClient(paula, HELENA_NAME);
        UUID camila = createClient(paula, CAMILA_NAME);
        UUID marina = createClient(paula, MARINA_NAME);
        UUID listId = readId(requestCreate(paula, listWithMembers(principal, member(helena, "READER"), member(camila, "EDITOR"))));

        var result = requestUpdate(paula, listId, listWithMembers(principal, member(helena, "EDITOR"), member(marina, "READER")));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.members").asArray().hasSize(2);
        assertThat(result).bodyJson().extractingPath("$.members[0].clientId").isEqualTo(helena.toString());
        assertThat(result).bodyJson().extractingPath("$.members[0].role").isEqualTo("EDITOR");
        assertThat(result).bodyJson().extractingPath("$.members[1].clientId").isEqualTo(marina.toString());
        assertThat(result).bodyJson().extractingPath("$.members[1].role").isEqualTo("READER");
        assertThat(jdbc.queryForObject("select count(*) from list_members", Integer.class)).isEqualTo(2);
    }

    @Test
    void principalInMembersIsIgnored() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID principal = createClient(paula, SERGIO_NAME);

        var result = requestCreate(paula, listWithMembers(principal, member(principal, "READER")));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.members").asArray().isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from list_members", Integer.class)).isZero();
    }

    @Test
    void promotingMemberToPrincipalKeepsTheirNotes() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID a = createClient(paula, SERGIO_NAME);
        UUID b = createClient(paula, HELENA_NAME);
        UUID listId = readId(requestCreate(paula, listWithMembers(a, member(b, "EDITOR"))));
        UUID productId = createProduct(paula, listId, createRoom(paula, listId, KITCHEN), MIXER);
        storeNote(productId, a, "Nota de A");
        storeNote(productId, b, "Nota de B");

        var result = requestUpdate(paula, listId, listWithMembers(b));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.clientId").isEqualTo(b.toString());
        assertThat(result).bodyJson().extractingPath("$.members").asArray().isEmpty();
        assertThat(noteOwners()).containsExactly(b);
    }

    @Test
    void demotingPrincipalToMemberKeepsTheirNotes() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID a = createClient(paula, SERGIO_NAME);
        UUID b = createClient(paula, HELENA_NAME);
        UUID listId = readId(requestCreate(paula, listWithMembers(a)));
        UUID productId = createProduct(paula, listId, createRoom(paula, listId, KITCHEN), MIXER);
        storeNote(productId, a, "Nota de A");

        var result = requestUpdate(paula, listId, listWithMembers(b, member(a, "EDITOR")));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(noteOwners()).containsExactly(a);
    }

    @Test
    void removingMemberDeletesTheirNotes() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID principal = createClient(paula, SERGIO_NAME);
        UUID helena = createClient(paula, HELENA_NAME);
        UUID camila = createClient(paula, CAMILA_NAME);
        UUID listId = readId(requestCreate(paula, listWithMembers(principal, member(helena, "EDITOR"), member(camila, "EDITOR"))));
        UUID productId = createProduct(paula, listId, createRoom(paula, listId, KITCHEN), MIXER);
        storeNote(productId, helena, "Nota de Helena");
        storeNote(productId, camila, "Nota de Camila");

        var result = requestUpdate(paula, listId, listWithMembers(principal, member(camila, "EDITOR")));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(noteOwners()).containsExactly(camila);
    }

    @Test
    void rejectsDuplicateMember() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID principal = createClient(paula, SERGIO_NAME);
        UUID helena = createClient(paula, HELENA_NAME);

        var result = requestCreate(paula, listWithMembers(principal, member(helena, "READER"), member(helena, "EDITOR")));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors.members").isEqualTo("Cada perfil pode aparecer só uma vez.");
    }

    @Test
    void rejectsMemberFromAnotherOffice() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        var marina = createAdmin(MARINA_NAME, MARINA_EMAIL);
        UUID principal = createClient(paula, SERGIO_NAME);
        UUID foreign = createClient(marina, HELENA_NAME);

        var result = requestCreate(paula, listWithMembers(principal, member(foreign, "READER")));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors.members").isEqualTo("Escolha um perfil do escritório.");
    }

    @Test
    void rejectsInvalidZipAndDocumentButAcceptsEmptyValues() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID principal = createClient(paula, SERGIO_NAME);
        Map<String, Object> invalid = listWithMembers(principal);
        invalid.put("siteZipCode", "123");
        invalid.put("contractorDocument", "11111111111");

        var rejected = requestCreate(paula, invalid);

        assertThat(rejected).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(rejected).bodyJson().extractingPath("$.errors.siteZipCode").isEqualTo("Digite o CEP com 8 números, como 30140-071.");
        assertThat(rejected).bodyJson().extractingPath("$.errors.contractorDocument").isEqualTo("Digite um CPF ou CNPJ válido.");

        var accepted = requestCreate(paula, Map.of("name", LIST_NAME, "clientId", principal, "members", List.of(), "siteZipCode", " ",
                "contractorDocument", "", "projectCode", ""));

        assertThat(accepted).hasStatus(HttpStatus.CREATED);
        assertThat(accepted).bodyJson().extractingPath("$.siteZipCode").isNull();
        assertThat(accepted).bodyJson().extractingPath("$.contractorDocument").isNull();
        assertThat(accepted).bodyJson().extractingPath("$.projectCode").isNull();
        assertThat(accepted).bodyJson().extractingPath("$.members").asArray().isEmpty();
    }

    @Test
    void rejectsTooLongProjectFields() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID principal = createClient(paula, SERGIO_NAME);
        Map<String, Object> list = listWithMembers(principal);
        list.put("projectCode", "a".repeat(41));
        list.put("contract", "a".repeat(121));
        list.put("contractorName", "a".repeat(121));
        list.put("siteAddress", "a".repeat(301));

        var result = requestCreate(paula, list);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        for (String field : List.of("projectCode", "contract", "contractorName", "siteAddress")) {
            assertThat(result).bodyJson().extractingPath("$.errors." + field).asString().isNotBlank();
        }
    }

    @Test
    void updateWithoutMembersIsRejectedAndKeepsMembersAndNotes() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID a = createClient(paula, SERGIO_NAME);
        UUID b = createClient(paula, HELENA_NAME);
        UUID listId = readId(requestCreate(paula, listWithMembers(a, member(b, "EDITOR"))));
        UUID productId = createProduct(paula, listId, createRoom(paula, listId, KITCHEN), MIXER);
        storeNote(productId, b, "Nota de B");

        var result = requestUpdate(paula, listId, Map.of("name", LIST_NAME, "clientId", a));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors.members").asString().isNotBlank();
        assertThat(jdbc.queryForObject("select count(*) from list_members", Integer.class)).isEqualTo(1);
        assertThat(noteOwners()).containsExactly(b);
    }

    @Test
    void nullMemberIsRejected() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID a = createClient(paula, SERGIO_NAME);
        Map<String, Object> list = listWithMembers(a);
        list.put("members", java.util.Collections.singletonList(null));

        assertThat(requestCreate(paula, list)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @SafeVarargs
    private Map<String, Object> listWithMembers(UUID principal, Map<String, Object>... members) {
        Map<String, Object> list = new HashMap<>();
        list.put("name", LIST_NAME);
        list.put("clientId", principal);
        list.put("members", List.of(members));
        list.put("projectCode", "P-1");
        list.put("contract", "Contrato 7");
        list.put("contractorName", "Maria");
        list.put("contractorDocument", "12.abc.345/01de-35");
        list.put("siteZipCode", "30140-071");
        list.put("siteAddress", "Rua A, 10");
        return list;
    }

    private Map<String, Object> member(UUID clientId, String role) {
        return Map.of("clientId", clientId, "role", role);
    }

    private UUID readId(MvcTestResult result) {
        return UUID.fromString(readJson(result, "$.id"));
    }

    private void storeNote(UUID productId, UUID clientId, String text) {
        jdbc.update("insert into product_client_notes (id, product_id, client_id, text, revision, changed_at, updated_at)"
                + " values (?, ?, ?, ?, 1, now(), now())", UUID.randomUUID(), productId, clientId, text);
    }

    private List<UUID> noteOwners() {
        return jdbc.queryForList("select client_id from product_client_notes", UUID.class);
    }

    private MvcTestResult requestLists(TestSession session) {
        return mvc.get().uri("/api/lists").header(HttpHeaders.AUTHORIZATION, bearer(session)).exchange();
    }

    private MvcTestResult requestCreate(TestSession session, Map<String, ?> list) {
        return mvc.post().uri("/api/lists")
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(list))
                .exchange();
    }

    private MvcTestResult requestList(TestSession session, UUID listId) {
        return mvc.get().uri("/api/lists/{id}", listId).header(HttpHeaders.AUTHORIZATION, bearer(session)).exchange();
    }

    private MvcTestResult requestUpdate(TestSession session, UUID listId, Map<String, ?> list) {
        return mvc.put().uri("/api/lists/{id}", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(list))
                .exchange();
    }

    private MvcTestResult requestDelete(TestSession session, UUID listId) {
        return mvc.delete().uri("/api/lists/{id}", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .exchange();
    }
}

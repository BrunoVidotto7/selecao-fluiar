package br.com.fluiar.selecao.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.BIG_DECIMAL;

import br.com.fluiar.selecao.model.CategoryGroup;
import br.com.fluiar.selecao.model.ProductImage;
import br.com.fluiar.selecao.repository.ProductImageRepository;
import br.com.fluiar.selecao.support.ApiIntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class ClientShoppingListControllerTest extends ApiIntegrationTest {
    private static final String PROFILE_CPF = "52998224725";
    private static final String PROFILE_BIRTH_DATE = "1985-03-25";

    @Autowired
    private ProductImageRepository productImageRepository;
    private TestSession admin;
    private TestSession owner;
    private TestSession other;
    private UUID clientId;
    private UUID otherClientId;
    private UUID listId;
    private UUID productId;

    @BeforeEach
    void prepareOwnedList() {
        admin = createAdmin("Admin", "admin@example.com");
        clientId = createClient(admin, "Client", "client@example.com");
        otherClientId = createClient(admin, "Other", "other@example.com");
        owner = inviteClient(admin, clientId);
        other = inviteClient(admin, otherClientId);
        listId = createList(admin, clientId, "Home");
        productId = createProduct(admin, listId, createRoom(admin, listId, "Kitchen"), "Chair");
    }

    @Test
    void clientsOnlyReadTheirOwnListsIncludingNewOnes() {
        UUID newList = createList(admin, clientId, "New list");
        var own = mvc.get().uri("/api/client/lists").header(HttpHeaders.AUTHORIZATION, bearer(owner)).exchange();
        assertThat(own).hasStatus(HttpStatus.OK);
        assertThat(own).bodyJson().extractingPath("$[*].id").asArray()
                .containsExactlyInAnyOrder(listId.toString(), newList.toString());
        assertThat(read(other, listId)).hasStatus(HttpStatus.NOT_FOUND);
        var otherOffice = createAdmin("Other office", "other-office@example.com");
        var remoteClient = createClient(otherOffice, "Remote", "remote@example.com");
        var remote = inviteClient(otherOffice, remoteClient);
        assertThat(read(remote, listId)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void clientListIncludesCategory() {
        var result = read(owner, listId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].category.group").isEqualTo("AMBIENTACAO");
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].category.name").isEqualTo("Outros");
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].category.deleted").isEqualTo(false);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].category.displayOrder").isEqualTo(1000);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].tags").asArray().isEmpty();
    }

    @Test
    void clientListIncludesLumpSumUnit() {
        UUID roomId = jdbc.queryForObject("select room_id from products where id = ?", UUID.class, productId);
        jdbc.update("delete from products where id = ?", productId);
        var created = mvc.post().uri("/api/lists/{listId}/products", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("roomId", roomId, "categoryId", categoryId(admin, "Outros"), "name", "Marcenaria",
                        "quantity", 2, "unit", "LUMP_SUM")))
                .exchange();
        assertThat(created).hasStatus(HttpStatus.CREATED);

        var result = read(owner, listId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].unit").isEqualTo("LUMP_SUM");
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].quantity").convertTo(BIG_DECIMAL)
                .isEqualByComparingTo("2");
    }

    @Test
    void clientListIncludesSortedTagsWithDeletedFlag() {
        UUID roomId = jdbc.queryForObject("select room_id from products where id = ?", UUID.class, productId);
        UUID freteId = tagId(admin, "Frete");
        UUID maoDeObraId = tagId(admin, "Mão de obra");
        UUID materialId = tagId(admin, "Material");
        var update = mvc.put().uri("/api/products/{id}", productId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("roomId", roomId, "categoryId", categoryId(admin, "Outros"), "name", "Chair",
                        "quantity", 1, "tagIds", List.of(materialId, freteId, maoDeObraId))))
                .exchange();
        assertThat(update).hasStatus(HttpStatus.OK);
        jdbc.update("update product_tags set deleted_at = now() where id = ?", freteId);

        var result = read(owner, listId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].category.group").isEqualTo("AMBIENTACAO");
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].tags[*].name").asArray()
                .containsExactly("Material", "Frete", "Mão de obra");
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].tags[*].deleted").asArray()
                .containsExactly(false, true, false);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[0].tags[*].displayOrder").asArray()
                .containsExactly(1, 3, 4);
    }

    @Test
    void clientListOrdersRoomProductsByGroupCategoryAndCreationOrder() {
        UUID roomId = jdbc.queryForObject("select room_id from products where id = ?", UUID.class, productId);
        UUID joineryId = categoryId(admin, CategoryGroup.AMBIENTACAO, "Marcenaria");
        UUID electricalId = categoryId(admin, CategoryGroup.CIVIL, "Elétrica");
        UUID hydraulicId = categoryId(admin, CategoryGroup.CIVIL, "Hidráulica");
        createProductInCategory(roomId, joineryId, "Marcenaria");
        createProductInCategory(roomId, electricalId, "Elétrica 1");
        createProductInCategory(roomId, hydraulicId, "Hidráulica");
        createProductInCategory(roomId, electricalId, "Elétrica 2");

        var result = read(owner, listId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.rooms[0].products[*].name").asArray()
                .containsExactly("Hidráulica", "Elétrica 1", "Elétrica 2", "Marcenaria", "Chair");
    }

    private void createProductInCategory(UUID roomId, UUID categoryId, String name) {
        var result = mvc.post().uri("/api/lists/{listId}/products", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("roomId", roomId, "categoryId", categoryId, "name", name, "quantity", 1)))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void clientListShowsTheImageUrlOnlyForProductsWithImage() {
        UUID imageId = productImageRepository.save(new ProductImage(productId, "image/png", new byte[] {1, 2, 3})).getId();
        createProduct(admin, listId, createRoom(admin, listId, "Bedroom"), "Lamp");

        var result = read(owner, listId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.rooms[?(@.name=='Kitchen')].products[0].imageUrl").asArray()
                .containsExactly("/api/images/" + imageId);
        assertThat(result).bodyJson().extractingPath("$.rooms[?(@.name=='Bedroom')].products[0].imageUrl").asArray()
                .containsExactly((Object) null);
    }

    @Test
    void privateDetailsShowPricesAndClientAccountsAreNotInTheSignature() {
        jdbc.update("update products set notes = 'Internal', unit_price = 10 where id = ?", productId);
        var response = read(owner, listId);
        assertThat(response).hasStatus(HttpStatus.OK);
        assertThat(response).bodyJson().extractingPath("$.clientId").isEqualTo(clientId.toString());
        assertThat(response).bodyJson().extractingPath("$.rooms[0].products[0].notes").isEqualTo("Internal");
        assertThat(response).bodyJson().extractingPath("$.rooms[0].products[0].unitPrice").isEqualTo(10.0);
        assertThat(response).bodyJson().extractingPath("$.signature.architectNames").asArray().containsExactly("Admin");
    }

    @Test
    void clientResponsesNeverIncludeTheProfileCpfOrBirthDate() throws Exception {
        jdbc.update("update clients set cpf = ?, birth_date = ? where id = ?", PROFILE_CPF,
                java.sql.Date.valueOf(PROFILE_BIRTH_DATE), clientId);
        var index = mvc.get().uri("/api/client/lists").header(HttpHeaders.AUTHORIZATION, bearer(owner)).exchange();
        var detail = read(owner, listId);
        for (var result : List.of(index, detail)) {
            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result.getResponse().getContentAsString()).doesNotContain(PROFILE_CPF, PROFILE_BIRTH_DATE);
        }
    }

    @Test
    void responseHidesProjectInfoAndMembers() {
        UUID reader = createClient(admin, "Reader", "reader@example.com");
        addMember(admin, listId, clientId, reader, "READER");
        var response = read(owner, listId);
        assertThat(response).hasStatus(HttpStatus.OK);
        for (String path : List.of("$.members", "$.projectCode", "$.contract", "$.contractorName",
                "$.contractorDocument", "$.siteZipCode", "$.siteAddress", "$.shareToken", "$.clientChanges")) {
            assertThat(response).bodyJson().doesNotHavePath(path);
        }
    }

    @Test
    void memberListsAppearForEditorAndReader() {
        UUID editorId = createClient(admin, "Editor", "editor@example.com");
        UUID readerId = createClient(admin, "Reader", "reader@example.com");
        var editor = inviteClient(admin, editorId);
        var reader = inviteClient(admin, readerId);
        setMembers(admin, listId, clientId, Map.of(editorId, "EDITOR", readerId, "READER"));

        for (var session : List.of(editor, reader)) {
            var summaries = mvc.get().uri("/api/client/lists").header(HttpHeaders.AUTHORIZATION, bearer(session)).exchange();
            assertThat(summaries).hasStatus(HttpStatus.OK);
            assertThat(summaries).bodyJson().extractingPath("$[*].id").asArray().containsExactly(listId.toString());
            assertThat(read(session, listId)).hasStatus(HttpStatus.OK);
        }
        assertThat(read(editor, listId)).bodyJson().extractingPath("$.canEdit").isEqualTo(true);
        assertThat(read(reader, listId)).bodyJson().extractingPath("$.canEdit").isEqualTo(false);
        assertThat(read(other, listId)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void readerSeesPricesAndInternalNotesButCannotEdit() {
        UUID readerId = createClient(admin, "Reader", "reader@example.com");
        var reader = inviteClient(admin, readerId);
        addMember(admin, listId, clientId, readerId, "READER");
        jdbc.update("update products set notes = 'Internal', unit_price = 10 where id = ?", productId);

        var response = read(reader, listId);

        assertThat(response).hasStatus(HttpStatus.OK);
        assertThat(response).bodyJson().extractingPath("$.canEdit").isEqualTo(false);
        assertThat(response).bodyJson().extractingPath("$.clientId").isEqualTo(readerId.toString());
        assertThat(response).bodyJson().extractingPath("$.rooms[0].products[0].notes").isEqualTo("Internal");
        assertThat(response).bodyJson().extractingPath("$.rooms[0].products[0].unitPrice").isEqualTo(10.0);
        for (var write : List.of(purchase(reader, "{\"bought\":true}"), notes(reader, "{\"clientNotes\":\"x\"}"))) {
            assertThat(write).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(write).bodyJson().extractingPath("$.detail").isEqualTo("Você só pode visualizar esta lista.");
        }
        assertThat(jdbc.queryForObject("select bought from products where id = ?", Boolean.class, productId)).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from product_client_notes", Integer.class)).isZero();
    }

    @Test
    void eachEditorHasOwnNote() {
        UUID editorId = createClient(admin, "Editor", "editor@example.com");
        var editor = inviteClient(admin, editorId);
        addMember(admin, listId, clientId, editorId, "EDITOR");

        assertThat(notes(owner, "{\"clientNotes\":\"From A\"}")).hasStatus(HttpStatus.OK);
        var saved = notes(editor, "{\"clientNotes\":\"From B\"}");

        assertThat(saved).hasStatus(HttpStatus.OK);
        var response = read(owner, listId);
        assertThat(response).bodyJson().extractingPath("$.rooms[0].products[0].clientNotes").asArray().hasSize(2);
        assertThat(response).bodyJson().extractingPath("$.rooms[0].products[0].clientNotes[?(@.clientName=='Client')].text")
                .asArray().containsExactly("From A");
        assertThat(response).bodyJson().extractingPath("$.rooms[0].products[0].clientNotes[?(@.clientName=='Editor')].text")
                .asArray().containsExactly("From B");
        assertThat(jdbc.queryForObject("select count(*) from product_client_notes", Integer.class)).isEqualTo(2);
    }

    @Test
    void savedNoteResponseHasUpdatedAt() {
        var saved = notes(owner, "{\"clientNotes\":\"First\"}");

        assertThat(saved).hasStatus(HttpStatus.OK);
        assertThat(saved).bodyJson().extractingPath("$.clientNotes[0].updatedAt").isNotNull();
        var firstUpdatedAt = Instant.parse(readJson(saved, "$.clientNotes[0].updatedAt"));

        var second = notes(owner, "{\"clientNotes\":\"Second\"}");

        assertThat(second).hasStatus(HttpStatus.OK);
        var secondUpdatedAt = Instant.parse(readJson(second, "$.clientNotes[0].updatedAt"));
        assertThat(secondUpdatedAt).isAfterOrEqualTo(firstUpdatedAt);
    }

    @Test
    void savingSameNoteTwiceKeepsOneRowAndNoNewRevision() {
        assertThat(notes(owner, "{\"clientNotes\":\"Same\"}")).hasStatus(HttpStatus.OK);
        assertThat(notes(owner, "{\"clientNotes\":\"Same\"}")).hasStatus(HttpStatus.OK);

        assertThat(jdbc.queryForObject("select count(*) from product_client_notes", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select client_change_revision from shopping_lists where id = ?", Long.class, listId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select revision from product_client_notes", Long.class)).isEqualTo(1L);
    }

    @Test
    void removedMemberGets404() {
        UUID editorId = createClient(admin, "Editor", "editor@example.com");
        var editor = inviteClient(admin, editorId);
        addMember(admin, listId, clientId, editorId, "EDITOR");
        assertThat(read(editor, listId)).hasStatus(HttpStatus.OK);

        setMembers(admin, listId, clientId, Map.of());

        assertThat(read(editor, listId)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(purchase(editor, "{\"bought\":true}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(notes(editor, "{\"clientNotes\":\"x\"}")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void editorPurchaseIsAttributedToTheEditor() {
        UUID editorId = createClient(admin, "Editor", "editor@example.com");
        var editor = inviteClient(admin, editorId);
        addMember(admin, listId, clientId, editorId, "EDITOR");

        assertThat(purchase(editor, "{\"bought\":true}")).hasStatus(HttpStatus.OK);

        assertThat(jdbc.queryForObject("select client_purchase_client_id from products where id = ?", UUID.class, productId))
                .isEqualTo(editorId);
    }

    @Test
    void clientFeedbackIsVisibleToAdminAndNoteIsDeletableWithoutChangingOtherFields() {
        assertThat(notes(owner, "{\"clientNotes\":\"  Ordered locally  \"}")).hasStatus(HttpStatus.OK);
        assertThat(purchase(owner, "{\"bought\":true}")).hasStatus(HttpStatus.OK);
        var product = mvc.get().uri("/api/products/{id}", productId).header(HttpHeaders.AUTHORIZATION, bearer(admin)).exchange();
        assertThat(product).bodyJson().extractingPath("$.clientNotes[0].text").isEqualTo("Ordered locally");
        assertThat(product).bodyJson().extractingPath("$.bought").isEqualTo(true);
        var delete = mvc.delete().uri("/api/products/{id}/client-notes/{clientId}", productId, clientId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin)).exchange();
        assertThat(delete).hasStatus(HttpStatus.NO_CONTENT);
        var after = mvc.get().uri("/api/products/{id}", productId).header(HttpHeaders.AUTHORIZATION, bearer(admin)).exchange();
        assertThat(after).bodyJson().extractingPath("$.bought").isEqualTo(true);
        assertThat(after).bodyJson().extractingPath("$.clientNotes").asArray().isEmpty();
    }

    @Test
    void forbiddenWritesAndMalformedBodiesCannotMutateTheProduct() {
        assertThat(purchase(other, "{\"bought\":true}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(notes(other, "{\"clientNotes\":\"Other\"}")).hasStatus(HttpStatus.NOT_FOUND);
        for (String body : new String[] {"{}", "{\"bought\":null}", "{\"bought\":\"true\"}",
                "{\"bought\":true,\"quantity\":9}", "{\"bought\":true,\"clientId\":\"forged\"}"}) {
            assertThat(purchase(owner, body)).hasStatus(HttpStatus.BAD_REQUEST);
        }
        assertThat(notes(owner, "{}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(notes(owner, json(Map.of("clientNotes", "a".repeat(1001))))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(notes(owner, json(Map.of("clientNotes", "a".repeat(1000))))).hasStatus(HttpStatus.OK);
        assertThat(notes(owner, "{\"clientNotes\":null}")).hasStatus(HttpStatus.OK);
        assertThat(read(owner, listId)).bodyJson().extractingPath("$.rooms[0].products[0].bought").isEqualTo(false);
    }

    @Test
    void transferringAListImmediatelyChangesItsOwner() {
        assertThat(notes(owner, "{\"clientNotes\":\"Existing note\"}")).hasStatus(HttpStatus.OK);
        var transfer = mvc.put().uri("/api/lists/{id}", listId).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "Home", "clientId", otherClientId, "members", List.of()))).exchange();
        assertThat(transfer).hasStatus(HttpStatus.OK);
        assertThat(read(owner, listId)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(purchase(owner, "{\"bought\":true}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(read(other, listId)).hasStatus(HttpStatus.OK);
        assertThat(read(other, listId)).bodyJson().extractingPath("$.rooms[0].products[0].clientNotes").asArray().isEmpty();
    }

    /** The owner's write waits for a concurrent transfer of the list and must not apply after it commits. */
    @Test
    void ownerWriteWaitingForATransferOfTheListIsNotFound() throws Exception {
        var result = requestsDuringConcurrentTransaction(() -> {
            jdbc.queryForObject("select id from shopping_lists where id = ? for update", UUID.class, listId);
            jdbc.update("update shopping_lists set client_id = ? where id = ?", otherClientId, listId);
        }, List.of(() -> purchase(owner, "{\"bought\":true}"))).getFirst();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(jdbc.queryForObject("select bought from products where id = ?", Boolean.class, productId)).isFalse();
    }

    @Test
    void recordsOnlyRealClientChangesAndKeepsLatestFieldSnapshots() {
        assertThat(purchase(owner, "{\"bought\":true}")).hasStatus(HttpStatus.OK);
        assertThat(jdbc.queryForMap("select * from products where id = ?", productId))
                .containsEntry("client_purchase_revision", 1L).containsEntry("client_purchase_value", true);
        purchase(owner, "{\"bought\":true}");
        notes(owner, "{\"clientNotes\":\"  Prefiro preto  \"}");
        notes(owner, "{\"clientNotes\":\"Prefiro preto\"}");
        assertThat(jdbc.queryForObject("select client_change_revision from shopping_lists where id = ?", Long.class, listId)).isEqualTo(2L);
        purchase(owner, "{\"bought\":false}");
        notes(owner, "{\"clientNotes\":null}");
        assertThat(jdbc.queryForMap("select * from products where id = ?", productId))
                .containsEntry("client_purchase_revision", 3L).containsEntry("client_purchase_value", false);
        assertThat(jdbc.queryForMap("select * from product_client_notes where product_id = ?", productId))
                .containsEntry("revision", 4L).containsEntry("text", null);
    }

    private MvcTestResult read(TestSession session, UUID id) {
        return mvc.get().uri("/api/client/lists/{id}", id).header(HttpHeaders.AUTHORIZATION, bearer(session)).exchange();
    }

    private MvcTestResult purchase(TestSession session, String body) {
        return mvc.patch().uri("/api/client/lists/{list}/products/{product}", listId, productId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session)).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult notes(TestSession session, String body) {
        return mvc.put().uri("/api/client/lists/{list}/products/{product}/client-notes", listId, productId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session)).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}

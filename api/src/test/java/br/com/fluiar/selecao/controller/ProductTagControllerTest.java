package br.com.fluiar.selecao.controller;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fluiar.selecao.support.ApiIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class ProductTagControllerTest extends ApiIntegrationTest {

    private static final String PAULA_NAME = "Paula Hooper";
    private static final String PAULA_EMAIL = "paula@fluiar.com.br";
    private static final String MARINA_NAME = "Marina Costa";
    private static final String MARINA_EMAIL = "marina@fluiar.com.br";
    private static final String SERGIO_NAME = "Sérgio Hooper";
    private static final String FRETE = "Frete";
    private static final String INSUMO = "Insumo";
    private static final String MAO_DE_OBRA = "Mão de obra";
    private static final String MATERIAL = "Material";
    private static final String MONTAGEM = "Montagem";
    private static final String NAME_REQUIRED = "Informe o nome da tag.";
    private static final String NAME_TOO_LONG = "Use até 60 caracteres.";
    private static final String NAME_IN_USE = "Já existe uma tag com esse nome.";
    private static final String LOCK_OFFICES = "select id from offices where id = ? for update";

    @Test
    void listsActiveTagsInDisplayOrder() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);

        var result = requestList(paula);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(names(result)).containsExactly(MATERIAL, INSUMO, FRETE, MAO_DE_OBRA);
        assertThat(result).bodyJson().extractingPath("$[*].productCount").asArray()
                .containsExactly(0, 0, 0, 0);
    }

    @Test
    void createsTagAndListsIt() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);

        var created = requestCreate(paula, MONTAGEM);

        assertThat(created).hasStatus(HttpStatus.CREATED);
        assertThat(created).bodyJson().extractingPath("$.name").isEqualTo(MONTAGEM);
        assertThat(created).bodyJson().extractingPath("$.productCount").isEqualTo(0);
        assertThat(names(requestList(paula))).containsExactly(MATERIAL, INSUMO, FRETE, MAO_DE_OBRA, MONTAGEM);
    }

    @Test
    void customTagsAppearAlphabeticallyAfterDefaultsAndRenamedOrRestoredDefaultsKeepPosition() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        assertThat(requestCreate(paula, "Urgente")).hasStatus(HttpStatus.CREATED);
        assertThat(requestCreate(paula, "Aluguel")).hasStatus(HttpStatus.CREATED);

        assertThat(names(requestList(paula)))
                .containsExactly(MATERIAL, INSUMO, FRETE, MAO_DE_OBRA, "Aluguel", "Urgente");

        UUID materialId = tagId(paula, MATERIAL);
        assertThat(requestRename(paula, materialId, "Z-Material")).hasStatus(HttpStatus.OK);
        UUID freteId = tagId(paula, FRETE);
        assertThat(requestDelete(paula, freteId)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(requestCreate(paula, "frete")).hasStatus(HttpStatus.CREATED);

        assertThat(names(requestList(paula)))
                .containsExactly("Z-Material", INSUMO, "frete", MAO_DE_OBRA, "Aluguel", "Urgente");
    }

    @Test
    void rejectsBlankAndTooLongNames() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);

        var blank = requestCreate(paula, "");
        var tooLong = requestCreate(paula, "a".repeat(61));

        assertThat(blank).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(blank).bodyJson().extractingPath("$.errors.name").isEqualTo(NAME_REQUIRED);
        assertThat(tooLong).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(tooLong).bodyJson().extractingPath("$.errors.name").isEqualTo(NAME_TOO_LONG);
    }

    @Test
    void rejectsDuplicateOfActiveIgnoringCaseAndAccents() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);

        for (String name : List.of("mao de obra", "MÃO DE OBRA ")) {
            var result = requestCreate(paula, name);

            assertThat(result).hasStatus(HttpStatus.CONFLICT);
            assertThat(result).bodyJson().extractingPath("$.errors.name").isEqualTo(NAME_IN_USE);
        }
    }

    @Test
    void recreatingDeletedTagRestoresIt() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID freteId = tagId(paula, FRETE);
        assertThat(requestDelete(paula, freteId)).hasStatus(HttpStatus.NO_CONTENT);

        var result = requestCreate(paula, "frete");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.id").isEqualTo(freteId.toString());
        assertThat(result).bodyJson().extractingPath("$.name").isEqualTo("frete");
        assertThat(result).bodyJson().extractingPath("$.productCount").isEqualTo(0);
        assertThat(names(requestList(paula))).contains("frete").doesNotContain(FRETE);
    }

    @Test
    void renamesTagAndChecksConflictsAgainstActiveAndDeleted() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID freteId = tagId(paula, FRETE);

        var ownCaseChange = requestRename(paula, freteId, "FRETE");
        assertThat(ownCaseChange).hasStatus(HttpStatus.OK);
        assertThat(ownCaseChange).bodyJson().extractingPath("$.id").isEqualTo(freteId.toString());
        assertThat(ownCaseChange).bodyJson().extractingPath("$.name").isEqualTo("FRETE");

        var renamed = requestRename(paula, freteId, "Entrega");
        assertThat(renamed).hasStatus(HttpStatus.OK);
        assertThat(renamed).bodyJson().extractingPath("$.id").isEqualTo(freteId.toString());
        assertThat(renamed).bodyJson().extractingPath("$.name").isEqualTo("Entrega");

        var conflictActive = requestRename(paula, freteId, "material");
        assertThat(conflictActive).hasStatus(HttpStatus.CONFLICT);
        assertThat(conflictActive).bodyJson().extractingPath("$.errors.name").isEqualTo(NAME_IN_USE);

        assertThat(requestDelete(paula, tagId(paula, INSUMO))).hasStatus(HttpStatus.NO_CONTENT);
        var conflictDeleted = requestRename(paula, freteId, INSUMO);
        assertThat(conflictDeleted).hasStatus(HttpStatus.CONFLICT);
        assertThat(conflictDeleted).bodyJson().extractingPath("$.errors.name").isEqualTo(NAME_IN_USE);
    }

    @Test
    void deleteHidesTagFromListAndSecondDeleteIs404() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID freteId = tagId(paula, FRETE);

        assertThat(requestDelete(paula, freteId)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(names(requestList(paula))).doesNotContain(FRETE);
        assertThat(requestDelete(paula, freteId)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void concurrentCreatesWithSameNameYieldOneRow() throws Exception {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);

        var results = requestsDuringConcurrentTransaction(
                () -> jdbc.queryForList(LOCK_OFFICES, paula.officeId()), List.of(
                        () -> requestCreate(paula, MONTAGEM),
                        () -> requestCreate(paula, MONTAGEM)));

        assertThat(statusesOf(results)).containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);
        assertThat(jdbc.queryForObject(
                "select count(*) from product_tags where office_id = ? and name_key = 'montagem'",
                Integer.class, paula.officeId())).isEqualTo(1);
    }

    @Test
    void anotherOfficeTagIs404() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        var marina = createAdmin(MARINA_NAME, MARINA_EMAIL);
        UUID marinaFrete = tagId(marina, FRETE);

        assertThat(requestRename(paula, marinaFrete, "Entrega")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(requestDelete(paula, marinaFrete)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(names(requestList(marina))).contains(FRETE);
    }

    @Test
    void clientAccountIsForbidden() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID clientId = createClient(paula, SERGIO_NAME);
        var client = createClientAccount(paula, clientId, "sergio@example.com");

        assertThat(requestList(client)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void productCountCountsProductsAndSurvivesDeleteAndRestore() {
        var paula = createAdmin(PAULA_NAME, PAULA_EMAIL);
        UUID listId = createList(paula, createClient(paula, SERGIO_NAME), "Lista");
        UUID roomId = createRoom(paula, listId, "Cozinha");
        UUID freteId = tagId(paula, FRETE);
        UUID categoryId = categoryId(paula, "Outros");
        for (String name : List.of("Cadeira", "Mesa")) {
            var created = mvc.post().uri("/api/lists/{listId}/products", listId)
                    .header(HttpHeaders.AUTHORIZATION, bearer(paula))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("roomId", roomId, "categoryId", categoryId, "name", name,
                            "quantity", 1, "tagIds", List.of(freteId))))
                    .exchange();
            assertThat(created).hasStatus(HttpStatus.CREATED);
        }

        var before = requestList(paula);
        assertThat(before).hasStatus(HttpStatus.OK);
        assertThat(before).bodyJson().extractingPath("$[?(@.name=='Frete')].productCount").asArray()
                .containsExactly(2);

        assertThat(requestDelete(paula, freteId)).hasStatus(HttpStatus.NO_CONTENT);
        var restored = requestCreate(paula, "frete");

        assertThat(restored).hasStatus(HttpStatus.CREATED);
        assertThat(restored).bodyJson().extractingPath("$.id").isEqualTo(freteId.toString());
        assertThat(restored).bodyJson().extractingPath("$.productCount").isEqualTo(2);
        var after = requestList(paula);
        assertThat(after).hasStatus(HttpStatus.OK);
        assertThat(after).bodyJson().extractingPath("$[?(@.name=='frete')].productCount").asArray()
                .containsExactly(2);
    }

    private List<String> names(MvcTestResult list) {
        String body = new String(list.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return JsonPath.read(body, "$[*].name");
    }

    private MvcTestResult requestList(TestSession session) {
        return mvc.get().uri("/api/office/tags").header(HttpHeaders.AUTHORIZATION, bearer(session)).exchange();
    }

    private MvcTestResult requestCreate(TestSession session, String name) {
        return mvc.post().uri("/api/office/tags").header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", name))).exchange();
    }

    private MvcTestResult requestRename(TestSession session, UUID id, String name) {
        return mvc.put().uri("/api/office/tags/{id}", id).header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", name))).exchange();
    }

    private MvcTestResult requestDelete(TestSession session, UUID id) {
        return mvc.delete().uri("/api/office/tags/{id}", id).header(HttpHeaders.AUTHORIZATION, bearer(session))
                .exchange();
    }
}

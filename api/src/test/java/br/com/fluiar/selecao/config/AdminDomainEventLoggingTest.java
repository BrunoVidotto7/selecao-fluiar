package br.com.fluiar.selecao.config;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fluiar.selecao.support.ApiIntegrationTest;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@ExtendWith(OutputCaptureExtension.class)
class AdminDomainEventLoggingTest extends ApiIntegrationTest {

    private static final String ADMIN_NAME = "Paula Hooper";
    private static final String ADMIN_EMAIL = "paula@fluiar.com.br";
    private static final String OTHER_ADMIN_NAME = "Marina Costa";
    private static final String OTHER_ADMIN_EMAIL = "marina@fluiar.com.br";

    private static final String CLIENT_NAME = "Cliente Privado";
    private static final String CLIENT_EMAIL = "privado@fluiar.com.br";
    private static final String CLIENT_PHONE = "31988887777";
    private static final String CLIENT_CPF = "52998224725";
    private static final String LIST_NAME = "Lista Secreta";
    private static final String PRODUCT_NAME = "Sofá Confidencial";
    private static final String PRODUCT_NOTES = "Obs interna privada";

    private static final String IMAGE_PATH = "/api/images/";
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final int SMALL_IMAGE_CONTENT_BYTES = 16;

    @Test
    void adminCrudAndPurchaseActionsEmitStructuredLogsWithoutPiiOrSecrets(CapturedOutput output) {
        var admin = createAdmin(ADMIN_NAME, ADMIN_EMAIL);
        String officeId = admin.officeId().toString();

        var createClientResult = mvc.post().uri("/api/clients")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                        "name", CLIENT_NAME,
                        "email", CLIENT_EMAIL,
                        "phone", CLIENT_PHONE,
                        "cpf", CLIENT_CPF)))
                .exchange();
        assertThat(createClientResult).hasStatus(HttpStatus.CREATED);
        UUID clientId = UUID.fromString(readJson(createClientResult, "$.id"));

        var updateClientResult = mvc.put().uri("/api/clients/{clientId}", clientId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                        "name", CLIENT_NAME,
                        "email", CLIENT_EMAIL,
                        "phone", CLIENT_PHONE,
                        "cpf", CLIENT_CPF)))
                .exchange();
        assertThat(updateClientResult).hasStatus(HttpStatus.OK);

        var createListResult = mvc.post().uri("/api/lists")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", LIST_NAME, "clientId", clientId, "members", List.of())))
                .exchange();
        assertThat(createListResult).hasStatus(HttpStatus.CREATED);
        UUID listId = UUID.fromString(readJson(createListResult, "$.id"));

        var updateListResult = mvc.put().uri("/api/lists/{listId}", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", LIST_NAME, "clientId", clientId, "members", List.of())))
                .exchange();
        assertThat(updateListResult).hasStatus(HttpStatus.OK);

        var rotateResult = mvc.post().uri("/api/lists/{listId}/share-token", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .exchange();
        assertThat(rotateResult).hasStatus(HttpStatus.OK);
        String rotatedToken = readJson(rotateResult, "$.shareToken");

        var activityResult = mvc.post().uri("/api/lists/{listId}/activity", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .exchange();
        assertThat(activityResult).hasStatus(HttpStatus.NO_CONTENT);

        UUID secondListId = createList(admin, clientId, "Lista temporária");
        var deleteListResult = mvc.delete().uri("/api/lists/{listId}", secondListId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .exchange();
        assertThat(deleteListResult).hasStatus(HttpStatus.NO_CONTENT);

        UUID room1Id = createRoom(admin, listId, "Sala");
        UUID room2Id = createRoom(admin, listId, "Cozinha");

        var renameRoomResult = mvc.put().uri("/api/rooms/{roomId}", room1Id)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "Sala Principal")))
                .exchange();
        assertThat(renameRoomResult).hasStatus(HttpStatus.OK);

        var reorderResult = mvc.put().uri("/api/lists/{listId}/room-order", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("roomIds", List.of(room2Id, room1Id))))
                .exchange();
        assertThat(reorderResult).hasStatus(HttpStatus.OK);

        var deleteRoomResult = mvc.delete().uri("/api/rooms/{roomId}", room2Id)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .exchange();
        assertThat(deleteRoomResult).hasStatus(HttpStatus.NO_CONTENT);

        UUID categoryId = categoryId(admin, "Outros");
        var createProductResult = mvc.post().uri("/api/lists/{listId}/products", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                        "roomId", room1Id,
                        "categoryId", categoryId,
                        "name", PRODUCT_NAME,
                        "quantity", 1,
                        "unit", "LUMP_SUM",
                        "notes", PRODUCT_NOTES)))
                .exchange();
        assertThat(createProductResult).hasStatus(HttpStatus.CREATED);
        UUID productId = UUID.fromString(readJson(createProductResult, "$.id"));

        var updateProductResult = mvc.put().uri("/api/products/{productId}", productId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                        "roomId", room1Id,
                        "categoryId", categoryId,
                        "name", PRODUCT_NAME,
                        "quantity", 1,
                        "unit", "LUMP_SUM",
                        "notes", PRODUCT_NOTES)))
                .exchange();
        assertThat(updateProductResult).hasStatus(HttpStatus.OK);

        var uploadResult = requestUpload(admin, productId, pngFile(smallPng()));
        assertThat(uploadResult).hasStatus(HttpStatus.OK);
        String imageUrl = readJson(uploadResult, "$.imageUrl");
        String imageId = imageUrl.substring(IMAGE_PATH.length());

        var deleteImageResult = mvc.delete().uri("/api/products/{productId}/image", productId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .exchange();
        assertThat(deleteImageResult).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(patchStatus(admin, productId, Map.of("bought", true))).hasStatus(HttpStatus.OK);
        assertThat(patchStatus(admin, productId, Map.of("bought", true))).hasStatus(HttpStatus.OK);
        assertThat(patchStatus(admin, productId, Map.of("bought", false, "quantity", 2))).hasStatus(HttpStatus.OK);

        var deleteProductResult = mvc.delete().uri("/api/products/{productId}", productId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .exchange();
        assertThat(deleteProductResult).hasStatus(HttpStatus.NO_CONTENT);

        var deleteClientResult = mvc.delete().uri("/api/clients/{clientId}", clientId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .exchange();
        assertThat(deleteClientResult).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(output.getOut())
                .contains("client result=created officeId=" + officeId + " clientId=" + clientId)
                .contains("client result=updated officeId=" + officeId + " clientId=" + clientId)
                .contains("client result=deleted officeId=" + officeId + " clientId=" + clientId)
                .contains("list result=created officeId=" + officeId + " listId=" + listId + " clientId=" + clientId)
                .contains("list result=updated officeId=" + officeId + " listId=" + listId + " clientId=" + clientId)
                .contains("list result=share_token_rotated officeId=" + officeId + " listId=" + listId)
                .contains("list.opened actor=admin officeId=" + officeId + " listId=" + listId)
                .contains("list result=deleted officeId=" + officeId + " listId=" + secondListId)
                .contains("room result=created officeId=" + officeId + " listId=" + listId + " roomId=" + room1Id)
                .contains("room result=created officeId=" + officeId + " listId=" + listId + " roomId=" + room2Id)
                .contains("room result=renamed officeId=" + officeId + " listId=" + listId + " roomId=" + room1Id)
                .contains("room result=reordered officeId=" + officeId + " listId=" + listId + " count=2")
                .contains("room result=deleted officeId=" + officeId + " listId=" + listId + " roomId=" + room2Id)
                .contains("product result=created officeId=" + officeId + " listId=" + listId + " roomId=" + room1Id
                        + " productId=" + productId + " unit=LUMP_SUM bought=false")
                .contains("product result=updated officeId=" + officeId + " listId=" + listId + " roomId=" + room1Id
                        + " productId=" + productId + " unit=LUMP_SUM bought=false")
                .contains("product.image result=updated officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId + " imageId=" + imageId)
                .contains("product.image result=deleted officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId)
                .contains("product.purchase actor=admin officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId + " bought=true changed=true")
                .contains("product.purchase actor=admin officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId + " bought=true changed=false")
                .contains("product.purchase actor=admin officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId + " bought=false changed=true")
                .contains("product result=quantity_updated officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId)
                .contains("product result=deleted officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId)
                .doesNotContain(CLIENT_NAME)
                .doesNotContain(CLIENT_EMAIL)
                .doesNotContain(CLIENT_PHONE)
                .doesNotContain(CLIENT_CPF)
                .doesNotContain(LIST_NAME)
                .doesNotContain(PRODUCT_NAME)
                .doesNotContain(PRODUCT_NOTES)
                .doesNotContain(rotatedToken);
    }

    @Test
    void failedAdminMutationsEmitNoSuccessEventLogs(CapturedOutput output) {
        var admin = createAdmin(ADMIN_NAME, ADMIN_EMAIL);
        var otherAdmin = createAdmin(OTHER_ADMIN_NAME, OTHER_ADMIN_EMAIL);
        UUID clientId = createClient(admin, CLIENT_NAME, CLIENT_EMAIL);
        UUID listId = createList(admin, clientId, LIST_NAME);
        UUID room1Id = createRoom(admin, listId, "Sala");
        UUID room2Id = createRoom(admin, listId, "Cozinha");
        UUID productId = createLumpSumProduct(admin, listId, room1Id);

        int beforeFailures = output.getOut().length();

        assertThat(mvc.delete().uri("/api/clients/{clientId}", clientId)
                .header(HttpHeaders.AUTHORIZATION, bearer(otherAdmin)).exchange()).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.delete().uri("/api/lists/{listId}", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(otherAdmin)).exchange()).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.delete().uri("/api/rooms/{roomId}", room1Id)
                .header(HttpHeaders.AUTHORIZATION, bearer(otherAdmin)).exchange()).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.delete().uri("/api/products/{productId}", productId)
                .header(HttpHeaders.AUTHORIZATION, bearer(otherAdmin)).exchange()).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(mvc.put().uri("/api/rooms/{roomId}", room1Id)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "Cozinha")))
                .exchange()).hasStatus(HttpStatus.CONFLICT);

        assertThat(patchStatus(admin, productId, Map.of("bought", true, "quantity", new BigDecimal("1.5"))))
                .hasStatus(HttpStatus.BAD_REQUEST);

        var invalidFile = new MockMultipartFile(
                "file", "texto.png", MediaType.IMAGE_PNG_VALUE, "not-an-image".getBytes(StandardCharsets.UTF_8));
        assertThat(requestUpload(admin, productId, invalidFile)).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(output.getOut().substring(beforeFailures))
                .doesNotContain("result=deleted")
                .doesNotContain("result=renamed")
                .doesNotContain("product.purchase")
                .doesNotContain("product result=quantity_updated")
                .doesNotContain("product.image");
    }

    private UUID createLumpSumProduct(TestSession session, UUID listId, UUID roomId) {
        var result = mvc.post().uri("/api/lists/{listId}/products", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                        "roomId", roomId,
                        "categoryId", categoryId(session, "Outros"),
                        "name", PRODUCT_NAME,
                        "quantity", 1,
                        "unit", "LUMP_SUM")))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return UUID.fromString(readJson(result, "$.id"));
    }

    private MvcTestResult patchStatus(TestSession session, UUID productId, Map<String, Object> body) {
        return mvc.patch().uri("/api/products/{productId}", productId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body))
                .exchange();
    }

    private MvcTestResult requestUpload(TestSession session, UUID productId, MockMultipartFile file) {
        return mvc.put().uri("/api/products/{productId}/image", productId)
                .multipart()
                .file(file)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .exchange();
    }

    private static MockMultipartFile pngFile(byte[] content) {
        return new MockMultipartFile("file", "foto.png", MediaType.IMAGE_PNG_VALUE, content);
    }

    private static byte[] smallPng() {
        byte[] image = new byte[PNG_SIGNATURE.length + SMALL_IMAGE_CONTENT_BYTES];
        System.arraycopy(PNG_SIGNATURE, 0, image, 0, PNG_SIGNATURE.length);
        return image;
    }
}

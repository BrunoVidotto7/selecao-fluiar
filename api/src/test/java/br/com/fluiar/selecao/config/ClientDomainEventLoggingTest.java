package br.com.fluiar.selecao.config;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fluiar.selecao.support.ApiIntegrationTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class ClientDomainEventLoggingTest extends ApiIntegrationTest {

    private static final String ADMIN_NAME = "Paula Hooper";
    private static final String ADMIN_EMAIL = "paula@fluiar.com.br";
    private static final String CLIENT_NAME = "Marina Sensível";
    private static final String CLIENT_EMAIL = "marina.log@fluiar.com.br";
    private static final String SECRET_NOTE = "Nota secreta do cliente";

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void clientActionsEmitStructuredLogsWithoutPiiOrSecrets(CapturedOutput output) {
        var admin = createAdmin(ADMIN_NAME, ADMIN_EMAIL);
        UUID clientId = createClient(admin, CLIENT_NAME, CLIENT_EMAIL);
        var client = inviteClient(admin, clientId);
        UUID listId = createList(admin, clientId, "Lista de compras");
        UUID roomId = createRoom(admin, listId, "Sala");
        UUID productId = createProduct(admin, listId, roomId, "Poltrona");
        String shareToken = shareTokenOf(admin, listId);
        String officeId = admin.officeId().toString();

        assertThat(recordActivity(client, listId)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(output.getOut()).contains(
                "list.opened actor=client officeId=" + officeId + " listId=" + listId + " clientId=" + clientId);

        assertThat(openShareLink(client, shareToken)).hasStatus(HttpStatus.OK);
        assertThat(output.getOut())
                .contains("list.share_link result=opened officeId=" + officeId + " listId=" + listId
                        + " userId=" + client.userId() + " role=CLIENT")
                .doesNotContain(shareToken);

        assertThat(setPurchase(client, listId, productId, true)).hasStatus(HttpStatus.OK);
        assertThat(output.getOut()).contains(
                "product.purchase actor=client officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId + " clientId=" + clientId + " bought=true changed=true");

        assertThat(setPurchase(client, listId, productId, true)).hasStatus(HttpStatus.OK);
        assertThat(output.getOut()).contains(
                "product.purchase actor=client officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId + " clientId=" + clientId + " bought=true changed=false");

        assertThat(setClientNotes(client, listId, productId, SECRET_NOTE)).hasStatus(HttpStatus.OK);
        assertThat(output.getOut()).contains(
                "product.client_note actor=client officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId + " clientId=" + clientId + " cleared=false changed=true");

        assertThat(setClientNotes(client, listId, productId, SECRET_NOTE)).hasStatus(HttpStatus.OK);
        assertThat(output.getOut()).contains(
                "product.client_note actor=client officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId + " clientId=" + clientId + " cleared=false changed=false");

        assertThat(setClientNotes(client, listId, productId, "")).hasStatus(HttpStatus.OK);
        assertThat(output.getOut()).contains(
                "product.client_note actor=client officeId=" + officeId + " listId=" + listId
                        + " productId=" + productId + " clientId=" + clientId + " cleared=true changed=true");

        assertThat(output.getOut())
                .doesNotContain(CLIENT_NAME)
                .doesNotContain(CLIENT_EMAIL)
                .doesNotContain(SECRET_NOTE)
                .doesNotContain(shareToken);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void readerCanLogActivityOpenButForbiddenAndUnauthorizedRequestsEmitNoEventLogs(CapturedOutput output) {
        var admin = createAdmin(ADMIN_NAME, ADMIN_EMAIL);
        UUID clientId = createClient(admin, CLIENT_NAME, CLIENT_EMAIL);
        UUID readerClientId = createClient(admin, "Leitora Teste", "leitora.log@fluiar.com.br");
        UUID unauthorizedClientId = createClient(admin, "Sem Acesso", "sem.acesso@fluiar.com.br");
        UUID listId = createList(admin, clientId, "Lista de compras");
        UUID roomId = createRoom(admin, listId, "Sala");
        UUID productId = createProduct(admin, listId, roomId, "Poltrona");
        addMember(admin, listId, clientId, readerClientId, "READER");
        var reader = inviteClient(admin, readerClientId);
        var unauthorized = inviteClient(admin, unauthorizedClientId);
        String shareToken = shareTokenOf(admin, listId);

        assertThat(recordActivity(reader, listId)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(output.getOut()).contains(
                "list.opened actor=client officeId=" + admin.officeId()
                        + " listId=" + listId + " clientId=" + readerClientId);

        int afterReaderOpen = output.getOut().length();
        assertThat(setPurchase(reader, listId, productId, true)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(setClientNotes(reader, listId, productId, "Nota bloqueada")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(recordActivity(unauthorized, listId)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(openShareLink(unauthorized, shareToken)).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(output.getOut().substring(afterReaderOpen))
                .doesNotContain("list.opened")
                .doesNotContain("product.purchase")
                .doesNotContain("product.client_note")
                .doesNotContain("list.share_link")
                .doesNotContain("clientId=" + unauthorizedClientId)
                .doesNotContain(shareToken);
    }

    private String shareTokenOf(TestSession admin, UUID listId) {
        var result = mvc.get().uri("/api/lists/{listId}", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.OK);
        return readJson(result, "$.shareToken");
    }

    private MvcTestResult recordActivity(TestSession session, UUID listId) {
        return mvc.post().uri("/api/client/lists/{listId}/activity", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .exchange();
    }

    private MvcTestResult openShareLink(TestSession session, String shareToken) {
        return mvc.get().uri("/api/public/lists/{shareToken}", shareToken)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .exchange();
    }

    private MvcTestResult setPurchase(TestSession session, UUID listId, UUID productId, boolean bought) {
        return mvc.patch().uri("/api/client/lists/{listId}/products/{productId}", listId, productId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("bought", bought)))
                .exchange();
    }

    private MvcTestResult setClientNotes(TestSession session, UUID listId, UUID productId, String clientNotes) {
        return mvc.put().uri("/api/client/lists/{listId}/products/{productId}/client-notes", listId, productId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("clientNotes", clientNotes)))
                .exchange();
    }
}

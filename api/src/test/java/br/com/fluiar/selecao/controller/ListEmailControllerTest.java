package br.com.fluiar.selecao.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import br.com.fluiar.selecao.exception.ErrorMessages;
import br.com.fluiar.selecao.support.ApiIntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class ListEmailControllerTest extends ApiIntegrationTest {
    private static final String LIST_NAME = "Lista de compras da casa";
    private static final String SERGIO_EMAIL = "sergio@example.com";
    private static final String HELENA_EMAIL = "helena@example.com";
    private static final String RECIPIENTS_REQUIRED = "Escolha pelo menos um perfil.";

    private TestSession paula;
    private UUID sergio;
    private UUID helena;
    private UUID listId;

    @BeforeEach
    void prepare() {
        paula = createAdmin("Paula", "paula@example.com");
        sergio = createClient(paula, "Sergio", SERGIO_EMAIL);
        helena = createClient(paula, "Helena", HELENA_EMAIL);
        listId = createList(paula, sergio, LIST_NAME);
        addMember(paula, listId, sergio, helena, "READER");
    }

    @Test
    void sendsTheListLinkToEachChosenProfile() {
        String shareToken = readJson(mvc.get().uri("/api/lists/{id}", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(paula)).exchange(), "$.shareToken");

        assertThat(requestSend(paula, listId, Map.of("clientIds", List.of(sergio, helena))))
                .hasStatus(HttpStatus.NO_CONTENT);

        for (var greeting : Map.of(SERGIO_EMAIL, "Olá, Sergio.", HELENA_EMAIL, "Olá, Helena.").entrySet()) {
            SimpleMailMessage sent = lastEmailTo(greeting.getKey());
            assertThat(sent.getSubject()).isEqualTo("Lista de compras — " + LIST_NAME);
            assertThat(sent.getText()).contains(greeting.getValue()).contains("/l/" + shareToken).contains("Paula")
                    .contains("Escritório de Paula");
        }
    }

    @Test
    void sendsAllEmailsInOneCall() {
        assertThat(requestSend(paula, listId, Map.of("clientIds", List.of(sergio, helena))))
                .hasStatus(HttpStatus.NO_CONTENT);

        ArgumentCaptor<SimpleMailMessage[]> batch = ArgumentCaptor.forClass(SimpleMailMessage[].class);
        verify(mailSender, times(1)).send(batch.capture());
        assertThat(batch.getValue()).hasSize(2);
    }

    @Test
    void repeatedProfileReceivesOneEmail() {
        assertThat(requestSend(paula, listId, Map.of("clientIds", List.of(sergio, sergio))))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(emailsTo(SERGIO_EMAIL)).hasSize(1);
    }

    @Test
    void requiresAtLeastOneProfile() {
        for (String body : List.of("{\"clientIds\":[]}", "{}")) {
            var result = requestSend(paula, listId, body);

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(readJson(result, "$.errors.clientIds")).isEqualTo(RECIPIENTS_REQUIRED);
        }
        verify(mailSender, never()).send(any(SimpleMailMessage[].class));
    }

    @Test
    void profileOutsideTheListIsNotFoundAndNothingIsSent() {
        UUID outsider = createClient(paula, "Fora", "fora@example.com");

        assertThat(requestSend(paula, listId, Map.of("clientIds", List.of(sergio, outsider))))
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(mailSender, never()).send(any(SimpleMailMessage[].class));
    }

    @Test
    void listOfAnotherOfficeIsNotFound() {
        TestSession marina = createAdmin("Marina", "marina@example.com");

        assertThat(requestSend(marina, listId, Map.of("clientIds", List.of(sergio))))
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(mailSender, never()).send(any(SimpleMailMessage[].class));
    }

    @Test
    void clientAccountCannotSend() {
        TestSession account = createClientAccount(paula, sergio, "login@example.com");

        assertThat(requestSend(account, listId, Map.of("clientIds", List.of(sergio))))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void mailFailureReportsEmailNotSent() {
        doThrow(new MailSendException("x")).when(mailSender).send(any(SimpleMailMessage[].class));

        var result = requestSend(paula, listId, Map.of("clientIds", List.of(sergio)));

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(readJson(result, "$.detail")).isEqualTo(ErrorMessages.EMAIL_NOT_SENT);
    }

    private MvcTestResult requestSend(TestSession session, UUID id, Object body) {
        return mvc.post().uri("/api/lists/{id}/share-email", id)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body instanceof String text ? text : json(body)).exchange();
    }
}

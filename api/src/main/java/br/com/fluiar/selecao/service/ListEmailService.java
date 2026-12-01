package br.com.fluiar.selecao.service;

import br.com.fluiar.selecao.config.AppProperties;
import br.com.fluiar.selecao.dto.ListEmailRequest;
import br.com.fluiar.selecao.exception.ApiException;
import br.com.fluiar.selecao.model.Client;
import br.com.fluiar.selecao.model.ShoppingList;
import br.com.fluiar.selecao.repository.OfficeRepository;
import br.com.fluiar.selecao.repository.ShoppingListRepository;
import br.com.fluiar.selecao.repository.UserRepository;
import br.com.fluiar.selecao.service.EmailService.ShoppingListRecipient;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ListEmailService {
    private static final Logger log = LoggerFactory.getLogger(ListEmailService.class);
    private static final String SHARE_PATH = "/l/";

    private final ShoppingListRepository lists;
    private final OfficeRepository offices;
    private final UserRepository users;
    private final EmailService emailService;
    private final TransactionTemplate transactionTemplate;
    private final String frontendUrl;

    public ListEmailService(ShoppingListRepository lists, OfficeRepository offices, UserRepository users,
            EmailService emailService, TransactionTemplate transactionTemplate, AppProperties properties) {
        this.lists = lists;
        this.offices = offices;
        this.users = users;
        this.emailService = emailService;
        this.transactionTemplate = transactionTemplate;
        this.frontendUrl = properties.frontendUrl();
    }

    /** The e-mails are sent after the lookup transaction ends, so the SMTP server never holds a database connection. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void send(UUID adminId, UUID officeId, UUID listId, ListEmailRequest request) {
        ListEmail email = transactionTemplate.execute(status -> prepare(adminId, officeId, listId, request));
        emailService.sendShoppingList(
                email.recipients(), email.senderName(), email.officeName(), email.listName(), email.link());
        log.info("list email result=sent officeId={} listId={} recipients={}", officeId, listId,
                email.recipients().size());
    }

    private ListEmail prepare(UUID adminId, UUID officeId, UUID listId, ListEmailRequest request) {
        ShoppingList list = lists.findInOffice(listId, officeId).orElseThrow(ApiException::notFound);
        List<ShoppingListRecipient> recipients = new LinkedHashSet<>(request.clientIds()).stream()
                .map(clientId -> list.profileOf(clientId).orElseThrow(ApiException::notFound))
                .map(ListEmailService::recipientOf)
                .toList();
        String officeName = offices.findById(officeId).orElseThrow(ApiException::notFound).getName();
        String senderName = users.findById(adminId).orElseThrow(ApiException::notFound).getName();
        return new ListEmail(recipients, senderName, officeName, list.getName(), frontendUrl + SHARE_PATH + list.getShareToken());
    }

    private static ShoppingListRecipient recipientOf(Client client) {
        return new ShoppingListRecipient(client.getEmail(), client.getName());
    }

    private record ListEmail(
            List<ShoppingListRecipient> recipients, String senderName, String officeName, String listName,
            String link) {
    }
}

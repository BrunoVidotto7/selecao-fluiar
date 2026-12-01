package br.com.fluiar.selecao.service;

import br.com.fluiar.selecao.config.AppProperties;
import java.util.List;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final String PASSWORD_RESET_SUBJECT = "Redefinição de senha — Seleção Fluiar";
    private static final String PASSWORD_RESET_TEXT = """
            Olá, %s.

            Recebemos um pedido para redefinir a senha da sua conta na Seleção Fluiar.
            Crie uma senha nova neste link (vale por 1 hora):
            %s

            Se não foi você, ignore este e-mail.""";
    private static final String INVITATION_SUBJECT = "Convite para suas listas — %s";
    private static final String INVITATION_TEXT = """
            %s convidou você para acessar suas listas de compras do escritório %s na Seleção Fluiar.

            Crie sua conta neste link (vale por 7 dias):
            %s""";
    private static final String SHOPPING_LIST_SUBJECT = "Lista de compras — %s";
    private static final String SHOPPING_LIST_TEXT = """
            Olá, %s.

            %s, do escritório %s, enviou a lista de compras "%s" para você na Seleção Fluiar.

            Abra a lista neste link (é preciso entrar com a sua conta):
            %s""";

    public record ShoppingListRecipient(String email, String name) {
    }

    private final JavaMailSender mailSender;
    private final String mailFrom;

    public EmailService(JavaMailSender mailSender, AppProperties appProperties) {
        this.mailSender = mailSender;
        this.mailFrom = appProperties.mailFrom();
    }

    public void sendPasswordReset(String to, String name, String resetLink) {
        send(to, PASSWORD_RESET_SUBJECT, PASSWORD_RESET_TEXT.formatted(name, resetLink));
    }

    public void sendInvitation(String to, String officeName, String inviterName, String invitationLink) {
        send(to,
                INVITATION_SUBJECT.formatted(officeName),
                INVITATION_TEXT.formatted(inviterName, officeName, invitationLink));
    }

    /** Sends every e-mail in one call, so the SMTP connection is opened once for all recipients. */
    public void sendShoppingList(List<ShoppingListRecipient> recipients, String senderName, String officeName,
            String listName, String listLink) {
        SimpleMailMessage[] emails = recipients.stream()
                .map(recipient -> message(
                        recipient.email(),
                        SHOPPING_LIST_SUBJECT.formatted(listName),
                        SHOPPING_LIST_TEXT.formatted(recipient.name(), senderName, officeName, listName, listLink)))
                .toArray(SimpleMailMessage[]::new);

        mailSender.send(emails);
    }

    private void send(String to, String subject, String text) {
        mailSender.send(message(to, subject, text));
    }

    private SimpleMailMessage message(String to, String subject, String text) {
        SimpleMailMessage email = new SimpleMailMessage();
        email.setFrom(mailFrom);
        email.setTo(to);
        email.setSubject(subject);
        email.setText(text);

        return email;
    }
}

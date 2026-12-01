package com.casrusil.siierpai.shared.infrastructure.mail;

import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.io.IOException;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * {@link org.springframework.mail.javamail.JavaMailSender} para el perfil {@code e2e}:
 * arma el mensaje igual que en dev/prod, pero en vez de abrir una conexión SMTP
 * lo escribe en el log (destinatarios, asunto y texto).
 */
public class LogOnlyMailSender extends JavaMailSenderImpl {

    private static final Logger logger = LoggerFactory.getLogger(LogOnlyMailSender.class);
    private static final int MAX_BODY_CHARS = 4000;

    @Override
    protected void doSend(MimeMessage[] mimeMessages, Object[] originalMessages) throws MailException {
        for (MimeMessage message : mimeMessages) {
            try {
                logger.info("[e2e] Correo NO enviado (perfil e2e). {}", describe(message));
            } catch (MessagingException | IOException e) {
                throw new MailPreparationException("No se pudo leer el correo para el log", e);
            }
        }
    }

    /** El health check de correo no debe intentar conectarse a SMTP. */
    @Override
    public void testConnection() {
        // sin conexión en e2e
    }

    private static String recipients(MimeMessage message) throws MessagingException {
        Address[] all = message.getRecipients(Message.RecipientType.TO);
        if (all == null || all.length == 0) {
            return "(sin destinatario)";
        }
        return Arrays.stream(all).map(Address::toString).collect(Collectors.joining(", "));
    }

    /** Destinatarios, asunto y texto del correo, tal como se escriben en el log. */
    static String describe(MimeMessage message) throws MessagingException, IOException {
        return "Para: " + recipients(message) + " | Asunto: " + message.getSubject() + "\n"
                + truncate(text(message));
    }

    /*
     * Se decide por el tipo del contenido y no por el Content-Type: antes de
     * saveChanges() un MimeMessage armado con MimeMessageHelper todavía no tiene
     * ese header y JavaMail lo reporta como text/plain.
     */
    private static String text(Part part) throws MessagingException, IOException {
        Object content = part.getContent();
        if (content instanceof Multipart multipart) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < multipart.getCount(); i++) {
                Part child = multipart.getBodyPart(i);
                if (Part.ATTACHMENT.equalsIgnoreCase(child.getDisposition())) {
                    sb.append("[adjunto: ").append(child.getFileName()).append("]\n");
                } else {
                    sb.append(text(child));
                }
            }
            return sb.toString();
        }
        if (content instanceof String str) {
            return str.endsWith("\n") ? str : str + "\n";
        }
        return "";
    }

    private static String truncate(String body) {
        return body.length() <= MAX_BODY_CHARS ? body : body.substring(0, MAX_BODY_CHARS) + "\n[...truncado]";
    }
}

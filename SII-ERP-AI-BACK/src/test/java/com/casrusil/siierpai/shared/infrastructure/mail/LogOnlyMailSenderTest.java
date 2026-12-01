package com.casrusil.siierpai.shared.infrastructure.mail;

import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.MimeMessageHelper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class LogOnlyMailSenderTest {

    private LogOnlyMailSender sender;

    @BeforeEach
    void setUp() {
        sender = new LogOnlyMailSender();
        // Si intentara conectarse, fallaría: no hay SMTP en este puerto.
        sender.setHost("127.0.0.1");
        sender.setPort(1);
    }

    @Test
    void enviaMimeConAdjuntoSinConectarseASmtp() throws Exception {
        MimeMessage message = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setTo("usuario@example.com");
        helper.setSubject("Invitación");
        helper.setText("<p>Enlace: http://localhost:3000/invite/abc</p>", true);
        helper.addAttachment("reporte.pdf", new ByteArrayResource(new byte[] {1, 2, 3}));

        assertThatCode(() -> sender.send(message)).doesNotThrowAnyException();
    }

    @Test
    void elLogIncluyeDestinatarioAsuntoTextoYNombreDelAdjunto() throws Exception {
        MimeMessage message = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setTo("usuario@example.com");
        helper.setSubject("Invitación");
        helper.setText("<p>Enlace: http://localhost:3000/invite/abc</p>", true);
        helper.addAttachment("reporte.pdf", new ByteArrayResource(new byte[] {1, 2, 3}));

        String logged = LogOnlyMailSender.describe(message);

        assertThat(logged)
                .contains("Para: usuario@example.com")
                .contains("Asunto: Invitación")
                .contains("http://localhost:3000/invite/abc")
                .contains("[adjunto: reporte.pdf]")
                .doesNotContain("MimeMultipart@");
    }

    @Test
    void enviaSimpleMailMessageSinConectarseASmtp() {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo("admin@example.com");
        message.setSubject("Mantención");
        message.setText("texto");

        assertThatCode(() -> sender.send(message)).doesNotThrowAnyException();
    }

    @Test
    void testConnectionNoAbreConexion() {
        assertThatCode(sender::testConnection).doesNotThrowAnyException();
    }
}

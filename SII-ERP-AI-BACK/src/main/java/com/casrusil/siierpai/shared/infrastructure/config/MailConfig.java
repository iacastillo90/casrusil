package com.casrusil.siierpai.shared.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import com.casrusil.siierpai.shared.infrastructure.mail.LogOnlyMailSender;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.Properties;

@Configuration
public class MailConfig {

    @Bean
    @Profile("!e2e")
    public JavaMailSender javaMailSender() {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost("smtp.gmail.com"); // Default place holder
        mailSender.setPort(587);

        mailSender.setUsername("user@example.com");
        mailSender.setPassword("password");

        Properties props = mailSender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.debug", "true");

        return mailSender;
    }

    /**
     * Perfil e2e: no se conecta a SMTP; cada correo queda solo en el log.
     */
    @Bean
    @Profile("e2e")
    public JavaMailSender logOnlyMailSender() {
        return new LogOnlyMailSender();
    }
}

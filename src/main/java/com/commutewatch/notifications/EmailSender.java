package com.commutewatch.notifications;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

@Component
class EmailSender {
    private final JavaMailSenderImpl mail;
    private final String from;
    private final boolean enabled;

    EmailSender(@Value("${smtp.enabled}") boolean requested, @Value("${smtp.host}") String host,
                @Value("${smtp.port}") int port, @Value("${smtp.username}") String user,
                @Value("${smtp.password}") String password, @Value("${smtp.from}") String from) {
        this.from = from;
        enabled = requested && !host.isBlank() && !user.isBlank() && !password.isBlank() && !from.isBlank();
        mail = new JavaMailSenderImpl();
        if (!enabled) return;
        mail.setHost(host);
        mail.setPort(port);
        mail.setUsername(user);
        mail.setPassword(password);
        mail.setDefaultEncoding("UTF-8");
        var settings = mail.getJavaMailProperties();
        settings.setProperty("mail.smtp.auth", "true");
        settings.setProperty("mail.smtp.starttls.enable", "true");
        settings.setProperty("mail.smtp.starttls.required", "true");
        settings.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        for (String timeout : new String[]{"connectiontimeout", "timeout", "writetimeout"}) {
            settings.setProperty("mail.smtp." + timeout, "5000");
        }
    }

    boolean enabled() {
        return enabled;
    }

    void send(String recipient, String body) {
        if (!enabled) throw new IllegalStateException("Email is disabled");
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(recipient);
        message.setSubject("CommuteWatch travel update");
        message.setText(body);
        mail.send(message);
    }
}

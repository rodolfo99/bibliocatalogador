package org.biblioframe.circulation;

import static org.biblioframe.core.Db.p;

import java.util.*;
import org.biblioframe.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NotificationWorker {
  private final Db db;
  private final JavaMailSenderImpl mail = new JavaMailSenderImpl();
  private final String host, from;

  public NotificationWorker(
      Db db,
      @Value("${app.smtp-host:}") String host,
      @Value("${app.smtp-port:587}") int port,
      @Value("${app.smtp-user:}") String user,
      @Value("${app.smtp-password:}") String password,
      @Value("${app.smtp-from:}") String from) {
    this.db = db;
    this.host = host;
    this.from = from;
    mail.setHost(host);
    mail.setPort(port);
    mail.setUsername(user);
    mail.setPassword(password);
    var p = mail.getJavaMailProperties();
    p.setProperty("mail.smtp.auth", String.valueOf(!user.isBlank()));
    p.setProperty("mail.smtp.starttls.enable", "true");
    p.setProperty("mail.smtp.starttls.required", "true");
    p.setProperty("mail.smtp.connectiontimeout", "5000");
    p.setProperty("mail.smtp.timeout", "10000");
    p.setProperty("mail.smtp.writetimeout", "10000");
  }

  @Scheduled(fixedDelay = 60000)
  public synchronized void send() {
    if (host.isBlank() || from.isBlank()) return;
    for (var n :
        db.list(
            "SELECT n.*,p.email,p.active FROM notification n JOIN patron p ON p.id=n.patron_id"
                + " WHERE n.status='QUEUED' AND n.attempts<3 ORDER BY n.created_at LIMIT 20",
            p())) {
      try {
        Problem.require(Boolean.TRUE.equals(n.get("active")), "Lector inactivo");
        var m = new SimpleMailMessage();
        m.setFrom(from);
        m.setTo(n.get("email").toString());
        m.setSubject(n.get("subject").toString());
        m.setText(n.get("body").toString());
        mail.send(m);
        db.update(
            "UPDATE notification SET status='SENT',sent_at=now(),attempts=attempts+1 WHERE id=:id",
            p("id", n.get("id")));
      } catch (Exception e) {
        db.update(
            "UPDATE notification SET status='FAILED',attempts=attempts+1,last_error='No se pudo"
                + " entregar el aviso; revise destinatario y configuración SMTP' WHERE id=:id",
            p("id", n.get("id")));
      }
    }
  }
}

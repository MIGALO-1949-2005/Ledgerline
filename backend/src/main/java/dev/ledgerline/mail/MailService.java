package dev.ledgerline.mail;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.Company;
import dev.ledgerline.BusinessRuleException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

// Envoie un document (PDF) par e-mail et note chaque envoi dans email_log.
// Sans serveur SMTP configuré (spring.mail.host vide, le cas sur le PC), rien ne part : l'envoi est « simulé »,
// mais il est noté comme les autres. En ligne : mettre SPRING_MAIL_HOST, _PORT, _USERNAME, _PASSWORD dans .env.
@Service
public class MailService {

	public enum Status { ENVOYE, SIMULE, ECHEC }

	// Ce qu'il faut pour envoyer un document : à qui, l'objet, le texte, et le PDF.
	public record Mail(String to, String subject, String text, String document, String fileName, byte[] pdf) {
	}

	public record SentMail(Long id, OffsetDateTime sentAt, String sentBy, String recipient, String subject, String document,
			Status status, String error) {
	}

	private final ObjectProvider<JavaMailSender> sender;

	private final JdbcTemplate jdbc;

	private final Company company;

	private final String host;

	public MailService(ObjectProvider<JavaMailSender> sender, JdbcTemplate jdbc, Company company,
			@Value("${spring.mail.host:}") String host) {
		this.sender = sender;
		this.jdbc = jdbc;
		this.company = company;
		this.host = host;
	}

	// Une adresse est obligatoire et doit être valable ; sinon on le dit avant d'essayer.
	public static String checkAddress(String to) {
		if (to == null || to.isBlank()) {
			throw new BusinessRuleException("Pas d'adresse e-mail : le client n'en a pas, saisis-en une.");
		}
		try {
			InternetAddress address = new InternetAddress(to.strip(), true);
			return address.getAddress();
		} catch (AddressException e) {
			throw new BusinessRuleException("Adresse e-mail invalide : " + to.strip() + ".");
		}
	}

	// Le serveur SMTP qui échoue n'annule pas la trace : l'échec est noté, puis signalé (502).
	public SentMail send(Mail mail, String sentBy) {
		String to = checkAddress(mail.to());
		JavaMailSender smtp = host.isBlank() ? null : sender.getIfAvailable();
		Status status = Status.SIMULE;
		String error = null;
		if (smtp != null) {
			try {
				MimeMessage message = smtp.createMimeMessage();
				MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
				helper.setFrom(from());
				helper.setTo(to);
				helper.setSubject(mail.subject());
				helper.setText(mail.text());
				helper.addAttachment(mail.fileName(), new ByteArrayResource(mail.pdf()), "application/pdf");
				smtp.send(message);
				status = Status.ENVOYE;
			} catch (MailException | MessagingException e) {
				status = Status.ECHEC;
				error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
				error = error.length() > 500 ? error.substring(0, 500) : error;
			}
		}
		Long id = jdbc.queryForObject("""
				INSERT INTO email_log (sent_by, recipient, subject, document, status, error)
				VALUES (?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, sentBy, to, mail.subject(), mail.document(),
				status.name(), error);
		if (status == Status.ECHEC) {
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Envoi impossible : le serveur d'e-mail a refusé.");
		}
		return query("WHERE id = ?", id).get(0);
	}

	// Les derniers envois, le plus récent d'abord.
	public List<SentMail> log(int limit) {
		return query("ORDER BY sent_at DESC, id DESC LIMIT ?", limit);
	}

	private List<SentMail> query(String where, Object arg) {
		return jdbc.query("SELECT id, sent_at, sent_by, recipient, subject, document, status, error FROM email_log " + where,
				(rs, i) -> new SentMail(rs.getLong("id"), rs.getObject("sent_at", OffsetDateTime.class), rs.getString("sent_by"),
						rs.getString("recipient"), rs.getString("subject"), rs.getString("document"),
						Status.valueOf(rs.getString("status")), rs.getString("error")),
				arg);
	}

	// L'expéditeur : l'e-mail de la société s'il est connu.
	private String from() {
		return company.email() == null || company.email().isBlank() ? "no-reply@ledgerline.example" : company.email();
	}

}

package dev.ledgerline.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.mail.MailService.Mail;
import dev.ledgerline.mail.MailService.Status;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

// Un serveur SMTP « configuré », remplacé par un faux (Mockito) : on regarde ce qui lui serait remis, sans rien envoyer.
@SpringBootTest
@TestPropertySource(properties = "spring.mail.host=smtp.exemple.test")
@Transactional
class SmtpTests {

	@MockitoBean
	private JavaMailSender smtp;

	@Autowired
	private MailService mail;

	private static final Mail INVOICE = new Mail("client@exemple.test", "Facture FAC-00001 – Exemple", "Bonjour,",
			"FAC-00001", "FAC-00001.pdf", "%PDF-test".getBytes(StandardCharsets.US_ASCII));

	@BeforeEach
	void messages() {
		when(smtp.createMimeMessage()).thenAnswer(i -> new MimeMessage((Session) null));
	}

	@Test
	void theMessageCarriesThePdfAndIsMarkedSent() throws Exception {
		assertThat(mail.send(INVOICE, "admin@ledgerline.example").status()).isEqualTo(Status.ENVOYE);

		ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
		verify(smtp).send(sent.capture());
		MimeMessage message = sent.getValue();
		message.saveChanges();
		assertThat(message.getAllRecipients()[0].toString()).isEqualTo("client@exemple.test");
		assertThat(message.getSubject()).isEqualTo("Facture FAC-00001 – Exemple");
		Multipart parts = (Multipart) message.getContent();
		assertThat(parts.getCount()).isEqualTo(2); // le texte, puis le PDF
		assertThat(parts.getBodyPart(1).getFileName()).isEqualTo("FAC-00001.pdf");
		assertThat(parts.getBodyPart(1).getContentType()).startsWith("application/pdf");
	}

	@Test
	void aRefusedMessageIsLoggedThenReported() {
		doThrow(new MailSendException("Relais refusé")).when(smtp).send(any(MimeMessage.class));
		assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> mail.send(INVOICE, "admin@ledgerline.example")))
			.isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(502));
		assertThat(mail.log(1).get(0).status()).isEqualTo(Status.ECHEC);
		assertThat(mail.log(1).get(0).error()).contains("Relais refusé");
	}

}

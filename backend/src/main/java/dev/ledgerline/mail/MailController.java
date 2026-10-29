package dev.ledgerline.mail;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.mail.MailService.SentMail;

// Le journal des e-mails, réservé aux ADMIN (règle dans SecurityConfig).
@RestController
public class MailController {

	private final MailService mail;

	public MailController(MailService mail) {
		this.mail = mail;
	}

	// Les 200 derniers envois : assez pour retrouver « est-ce que la facture est partie ? ».
	@GetMapping("/api/emails")
	public List<SentMail> log() {
		return mail.log(200);
	}

}

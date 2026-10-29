package dev.ledgerline.mail;

import jakarta.validation.constraints.Size;

// to vide : l'e-mail du client (fiche Contacts). Sinon, l'adresse saisie (contrôlée par MailService.checkAddress).
public record EmailRequest(@Size(max = 200, message = "L'adresse fait au plus 200 caractères.") String to) {

	public String toOr(String clientEmail) {
		return to == null || to.isBlank() ? clientEmail : to;
	}

}

package dev.ledgerline;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

// Identité légale de la société qui émet les documents (lue dans application.properties, clés ledgerline.company.*).
// @Validated : si l'ICE configuré n'a pas 15 chiffres, l'application refuse de démarrer, plutôt que d'imprimer
// des factures fausses.
@ConfigurationProperties("ledgerline.company")
@Validated
public record Company(
		@NotBlank String name,
		@NotBlank String address,
		@Pattern(regexp = "[0-9]{15}", message = "L'ICE de la société fait exactement 15 chiffres.") String ice,
		@Pattern(regexp = "[0-9]{1,15}", message = "L'IF de la société ne contient que des chiffres.") String taxId,
		@NotBlank String tradeRegister,
		@NotBlank String professionalTax,
		String phone,
		String email) {

	// La ligne d'identifiants exigée sur une facture marocaine (art. 145 du CGI).
	public String legalLine() {
		return "ICE : %s · IF : %s · RC : %s · TP : %s".formatted(ice, taxId, tradeRegister, professionalTax);
	}

}

package dev.ledgerline.partner;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Ce que l'écran envoie pour créer un contact. Les règles sont vérifiées avant d'arriver au service.
public record PartnerRequest(
		@NotNull(message = "Le type est obligatoire.")
		Partner.Type type,

		@NotBlank(message = "Le nom est obligatoire.")
		@Size(max = 200, message = "Le nom fait au plus 200 caractères.")
		String name,

		@Size(max = 100, message = "La ville fait au plus 100 caractères.")
		String city,

		@Pattern(regexp = "^$|^[+0-9 ()-]{6,30}$", message = "Téléphone invalide (chiffres, espaces, + - ( ) seulement).")
		String phone,

		@Email(message = "Email invalide.")
		@Size(max = 200, message = "L'email fait au plus 200 caractères.")
		String email,

		@Pattern(regexp = "^$|^[0-9]{15}$", message = "L'ICE fait exactement 15 chiffres.")
		String ice,

		@Pattern(regexp = "^$|^[0-9]{1,15}$", message = "L'IF ne contient que des chiffres (15 au plus).")
		String taxId,

		@Size(max = 50, message = "Le RC fait au plus 50 caractères.")
		String tradeRegister) {
}

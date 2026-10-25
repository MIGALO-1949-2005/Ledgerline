package dev.ledgerline.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserRequest(
		@NotBlank(message = "Le nom est obligatoire.")
		@Size(max = 200, message = "Le nom fait au plus 200 caractères.")
		String name,

		@NotBlank(message = "L'email est obligatoire.")
		@Email(message = "Email invalide.")
		@Size(max = 200, message = "L'email fait au plus 200 caractères.")
		String email,

		// 72 : au-delà, BCrypt ignore la fin du mot de passe.
		@NotNull(message = "Le mot de passe est obligatoire.")
		@Size(min = 12, max = 72, message = "Le mot de passe fait entre 12 et 72 caractères.")
		String password,

		@NotNull(message = "Le rôle est obligatoire.")
		AppUser.Role role) {
}

package dev.ledgerline.user;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// Mêmes règles que UserRequest.password.
public record PasswordResetRequest(
		@NotNull(message = "Le mot de passe est obligatoire.")
		@Size(min = 12, max = 72, message = "Le mot de passe fait entre 12 et 72 caractères.")
		String password) {
}

package dev.ledgerline.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// Changer son mot de passe : l'ancien est toujours redemandé, même si on est déjà connecté.
// Mêmes règles que UserRequest pour le nouveau (72 : au-delà, BCrypt ignore la fin).
public record PasswordChangeRequest(
		@NotBlank(message = "Le mot de passe actuel est obligatoire.")
		String currentPassword,

		@NotNull(message = "Le nouveau mot de passe est obligatoire.")
		@Size(min = 12, max = 72, message = "Le mot de passe fait entre 12 et 72 caractères.")
		String newPassword) {
}

package dev.ledgerline.user;

// Pas de passwordHash ici : il ne sort jamais de l'API.
public record UserResponse(Long id, String name, String email, AppUser.Role role) {

	public static UserResponse from(AppUser u) {
		return new UserResponse(u.getId(), u.getName(), u.getEmail(), u.getRole());
	}

}

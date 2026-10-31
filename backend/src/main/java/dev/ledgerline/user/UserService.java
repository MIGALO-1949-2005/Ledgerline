package dev.ledgerline.user;

import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {

	private final AppUserRepository users;

	private final PasswordEncoder passwordEncoder;

	public UserService(AppUserRepository users, PasswordEncoder passwordEncoder) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
	}

	public List<UserResponse> list() {
		return users.findAllByOrderByNameAsc().stream().map(UserResponse::from).toList();
	}

	public UserResponse create(UserRequest r) {
		String email = normalizeEmail(r.email());
		if (users.existsByEmail(email)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Cet email est déjà utilisé.");
		}
		AppUser saved = users.save(new AppUser(r.name().trim(), email, passwordEncoder.encode(r.password()), r.role()));
		return UserResponse.from(saved);
	}

	// L'admin donne un nouveau mot de passe à quelqu'un qui a oublié le sien.
	// changePasswordHash augmente sessionVersion : SessionValidator coupe toutes ses sessions ouvertes.
	// shortcut: on n'oblige pas à changer le mot de passe à la prochaine connexion ; ajouter un drapeau
	// « mustChangePassword » si plusieurs personnes connaissent ces mots de passe provisoires.
	public void resetPassword(Long id, String password, String currentEmail) {
		AppUser user = users.findById(id)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Utilisateur introuvable."));
		// Pour soi-même, Mon compte redemande l'ancien mot de passe : une session volée ne doit pas l'éviter.
		if (user.getEmail().equals(currentEmail)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pour ton propre compte, utilise Mon compte.");
		}
		user.changePasswordHash(passwordEncoder.encode(password));
		users.save(user);
	}

	// Même email en majuscules ou minuscules = même personne.
	public static String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

}

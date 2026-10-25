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

	// Même email en majuscules ou minuscules = même personne.
	public static String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

}

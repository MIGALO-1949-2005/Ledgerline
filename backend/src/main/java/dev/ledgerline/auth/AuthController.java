package dev.ledgerline.auth;

import java.time.Duration;
import java.time.Instant;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.audit.AuditInterceptor;
import dev.ledgerline.user.AppUser;
import dev.ledgerline.user.AppUserRepository;
import dev.ledgerline.user.UserResponse;
import dev.ledgerline.user.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

	static final Duration TOKEN_LIFETIME = Duration.ofHours(8);

	// Le jeton n'est PAS dans la réponse : il part dans un cookie HttpOnly, que le JavaScript ne peut pas lire.
	public record LoginResponse(UserResponse user) {
	}

	private final AppUserRepository users;

	private final PasswordEncoder passwordEncoder;

	private final JwtEncoder jwtEncoder;

	private final AuthCookie cookie;

	private final LoginThrottle throttle;

	// Empreinte d'un mot de passe bidon : on vérifie même quand l'email n'existe pas,
	// pour que le temps de réponse ne révèle pas quels emails ont un compte.
	private final String dummyHash;

	public AuthController(AppUserRepository users, PasswordEncoder passwordEncoder, JwtEncoder jwtEncoder,
			AuthCookie cookie, LoginThrottle throttle) {
		this.throttle = throttle;
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.jwtEncoder = jwtEncoder;
		this.cookie = cookie;
		this.dummyHash = passwordEncoder.encode("mot-de-passe-bidon");
	}

	@PostMapping("/login")
	public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest,
			HttpServletResponse response) {
		String email = UserService.normalizeEmail(request.email());
		httpRequest.setAttribute(AuditInterceptor.ACTOR, email); // le journal note qui a tenté, réussi ou non
		String ip = httpRequest.getRemoteAddr();
		throttle.check(email, ip); // trop d'échecs récents : 429, sans même regarder le mot de passe
		AppUser user = users.findByEmail(email).orElse(null);
		boolean ok = passwordEncoder.matches(request.password(), user != null ? user.getPasswordHash() : dummyHash);
		if (user == null || !ok) {
			throttle.failed(email, ip);
			// Même message dans les deux cas : on ne dit pas si c'est l'email ou le mot de passe qui est faux.
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email ou mot de passe incorrect.");
		}
		throttle.succeeded(email);
		issueToken(user, response);
		return new LoginResponse(UserResponse.from(user));
	}

	// Le jeton (signé, 8 h) part dans un cookie HttpOnly. "ver" = la version des sessions de l'utilisateur.
	private void issueToken(AppUser user, HttpServletResponse response) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer("ledgerline")
			.subject(user.getEmail())
			.issuedAt(now)
			.expiresAt(now.plus(TOKEN_LIFETIME))
			.claim("role", user.getRole().name())
			.claim("uid", user.getId())
			.claim("ver", user.getSessionVersion())
			.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
		response.addHeader(HttpHeaders.SET_COOKIE, cookie.create(token, TOKEN_LIFETIME));
	}

	// Se déconnecter = demander au navigateur d'effacer le cookie (le JavaScript, lui, ne peut pas y toucher).
	@PostMapping("/logout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void logout(HttpServletResponse response) {
		response.addHeader(HttpHeaders.SET_COOKIE, cookie.clear());
	}

	// Changer son propre mot de passe. L'ancien est redemandé : quelqu'un qui trouverait une session ouverte
	// ne peut pas le changer et bloquer le vrai propriétaire.
	// Les autres sessions ouvertes (autre PC, jeton volé) sont coupées ; celle-ci reçoit un nouveau jeton.
	@PostMapping("/password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void changePassword(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PasswordChangeRequest request,
			HttpServletRequest httpRequest, HttpServletResponse response) {
		AppUser user = users.findByEmail(jwt.getSubject())
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
		// Même protection qu'à la connexion : une session volée ne doit pas pouvoir deviner l'ancien mot de passe.
		throttle.check(user.getEmail(), httpRequest.getRemoteAddr());
		if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
			throttle.failed(user.getEmail(), httpRequest.getRemoteAddr());
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mot de passe actuel incorrect.");
		}
		if (request.newPassword().equals(request.currentPassword())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le nouveau mot de passe doit être différent de l'actuel.");
		}
		user.changePasswordHash(passwordEncoder.encode(request.newPassword()));
		users.save(user);
		issueToken(user, response);
	}

	// Qui suis-je ? Relit l'utilisateur en base : un compte supprimé ne passe plus.
	@GetMapping("/me")
	public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
		return users.findByEmail(jwt.getSubject())
			.map(UserResponse::from)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
	}

}

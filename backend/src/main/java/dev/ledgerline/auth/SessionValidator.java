package dev.ledgerline.auth;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import dev.ledgerline.user.AppUser;
import dev.ledgerline.user.AppUserRepository;

// Un jeton bien signé ne suffit pas : on relit l'utilisateur en base à chaque requête.
// Refusé si le compte n'existe plus, si son rôle a changé, ou si son mot de passe a changé depuis la connexion.
class SessionValidator implements OAuth2TokenValidator<Jwt> {

	private static final OAuth2TokenValidatorResult REVOKED =
			OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Session révoquée.", null));

	private final AppUserRepository users;

	SessionValidator(AppUserRepository users) {
		this.users = users;
	}

	@Override
	public OAuth2TokenValidatorResult validate(Jwt jwt) {
		AppUser user = users.findByEmail(jwt.getSubject()).orElse(null);
		// Les jetons d'avant cette règle n'ont pas de "ver" : ils comptent comme la version 0.
		Number version = jwt.getClaim("ver");
		boolean ok = user != null && user.getRole().name().equals(jwt.getClaimAsString("role"))
				&& user.getSessionVersion() == (version == null ? 0 : version.intValue());
		return ok ? OAuth2TokenValidatorResult.success() : REVOKED;
	}

}

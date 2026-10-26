package dev.ledgerline.auth;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

// Le jeton de connexion voyage dans un cookie, pas dans le code JavaScript :
// - HttpOnly : aucun script de la page ne peut le lire (un script piraté ne peut pas le voler) ;
// - Secure   : envoyé seulement en HTTPS (les navigateurs acceptent aussi http://localhost) ;
// - SameSite=Strict : jamais envoyé quand la requête vient d'un autre site ;
// - Path=/api : envoyé seulement aux appels de l'API.
@Component
public class AuthCookie {

	public static final String NAME = "ledgerline_token";

	private final boolean secure;

	public AuthCookie(@Value("${ledgerline.cookie.secure:true}") boolean secure) {
		this.secure = secure;
	}

	public String create(String token, Duration lifetime) {
		return build(token, lifetime).toString();
	}

	// Pour se déconnecter : même cookie, vide, qui expire tout de suite.
	public String clear() {
		return build("", Duration.ZERO).toString();
	}

	public static String read(HttpServletRequest request) {
		if (request.getCookies() == null) {
			return null;
		}
		for (Cookie cookie : request.getCookies()) {
			if (NAME.equals(cookie.getName()) && !cookie.getValue().isBlank()) {
				return cookie.getValue();
			}
		}
		return null;
	}

	private ResponseCookie build(String value, Duration maxAge) {
		return ResponseCookie.from(NAME, value)
			.httpOnly(true)
			.secure(secure)
			.sameSite("Strict")
			.path("/api")
			.maxAge(maxAge)
			.build();
	}

}

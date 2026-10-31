package dev.ledgerline.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import dev.ledgerline.user.AppUser;
import dev.ledgerline.user.AppUserRepository;

// Un VRAI serveur HTTP, comme en production. MockMvc ne passe pas par la page d'erreur interne /error :
// il n'avait pas vu qu'un 403 devenait 401 en vrai (et que l'écran déconnectait alors l'utilisateur).
// Aucune donnée n'est écrite : les requêtes acceptées sont volontairement invalides (réponse 400).
// Seul un compte commercial de test existe le temps d'un test : le jeton doit désigner un vrai utilisateur.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RealServerSecurityTests {

	@LocalServerPort
	private int port;

	@Autowired
	private JwtEncoder jwtEncoder;

	@Autowired
	private AppUserRepository users;

	private final HttpClient http = HttpClient.newHttpClient();

	private static final String EMAIL = "reel.test@ledgerline.example";

	@BeforeEach
	void aCommercial() {
		users.findByEmail(EMAIL).ifPresent(users::delete);
		users.save(new AppUser("Test serveur réel", EMAIL, "{noop}pas-utilisé", AppUser.Role.COMMERCIAL));
	}

	@AfterEach
	void removeIt() {
		users.findByEmail(EMAIL).ifPresent(users::delete);
	}

	private String token(String role) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder().issuer("ledgerline").subject(EMAIL)
			.issuedAt(now).expiresAt(now.plusSeconds(300)).claim("role", role).build();
		return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
	}

	private HttpResponse<String> post(String path, String... headers) throws Exception {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
			.header("Content-Type", "application/json")
			.header("Accept", "*/*")
			.POST(HttpRequest.BodyPublishers.ofString("{}"));
		for (int i = 0; i < headers.length; i += 2) {
			request.header(headers[i], headers[i + 1]);
		}
		return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
	}

	@Test
	void aMissingRoleIsA403NotA401() throws Exception {
		assertThat(post("/api/products", "Authorization", "Bearer " + token("COMMERCIAL")).statusCode()).isEqualTo(403);
		assertThat(post("/api/users/1/password", "Authorization", "Bearer " + token("COMMERCIAL")).statusCode()).isEqualTo(403);
	}

	@Test
	void aCookieWriteWithoutCsrfHeaderIsA403() throws Exception {
		String cookie = AuthCookie.NAME + "=" + token("COMMERCIAL") + "; XSRF-TOKEN=jeton-csrf";
		assertThat(post("/api/partners", "Cookie", cookie).statusCode()).isEqualTo(403);
		// Avec l'en-tête : le contrôle CSRF passe, et la requête arrive à la validation (corps vide → 400).
		assertThat(post("/api/partners", "Cookie", cookie, "X-XSRF-TOKEN", "jeton-csrf").statusCode()).isEqualTo(400);
	}

	@Test
	void noLoginAtAllIsA401() throws Exception {
		assertThat(post("/api/partners").statusCode()).isEqualTo(401);
	}

}

package dev.ledgerline.auth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import dev.ledgerline.user.AppUserRepository;

@Configuration
public class SecurityConfig {

	private final SecretKey key;

	public SecurityConfig(@Value("${ledgerline.jwt.secret}") String secret) {
		if (secret.length() < 32) {
			throw new IllegalStateException("ledgerline.jwt.secret doit faire au moins 32 caractères.");
		}
		this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	// Qui a le droit de faire quoi. La première règle qui correspond gagne.
	@Bean
	SecurityFilterChain api(HttpSecurity http) throws Exception {
		return http
			.authorizeHttpRequests(auth -> auth
				// Quand une erreur arrive (403, 404...), le serveur la renvoie vers sa page /error. Ce renvoi interne
				// doit passer, sinon il est lui-même refusé et le vrai code (ex. 403) est remplacé par un 401.
				.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
				.requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/logout").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/auth/password").authenticated()
				.requestMatchers(HttpMethod.GET, "/api/hello").permitAll()
				.requestMatchers("/api/users/**").hasRole("ADMIN")
				.requestMatchers("/api/audit").hasRole("ADMIN")
				.requestMatchers("/api/vat", "/api/vat/**").hasRole("ADMIN")
				.requestMatchers("/api/accounting/**").hasRole("ADMIN")
				.requestMatchers("/api/fixed-assets", "/api/fixed-assets/**").hasRole("ADMIN")
				.requestMatchers("/api/bank/**").hasRole("ADMIN")
				.requestMatchers("/api/emails").hasRole("ADMIN")
				.requestMatchers("/api/employees", "/api/employees/**", "/api/payroll/**").hasRole("ADMIN")
				.requestMatchers(HttpMethod.POST, "/api/supplier-invoices/*/payments").hasRole("ADMIN")
				.requestMatchers(HttpMethod.POST, "/api/supplier-invoices/*/credit-notes").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers("/api/dashboard/finance", "/api/dashboard/forecast").hasRole("ADMIN")
				.requestMatchers("/api/dashboard").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.POST, "/api/products").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.POST, "/api/partners").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.PUT, "/api/partners/*").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.POST, "/api/quotes", "/api/quotes/**").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.PUT, "/api/quotes/**").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.POST, "/api/orders/*/invoice", "/api/invoices/**").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.POST, "/api/orders/*/deliveries").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.POST, "/api/effects/*/*").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.POST, "/api/purchases", "/api/purchases/**").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.PUT, "/api/products/*/bom").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.POST, "/api/manufacturing", "/api/manufacturing/**").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.POST, "/api/stock/**").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.PUT, "/api/stock/**").hasAnyRole("ADMIN", "MAGASINIER")
				// Lectures : chacun ne voit que ce dont son métier a besoin (moindre privilège).
				// Les ventes facturées (montants dus par les clients) : pas le magasinier.
				.requestMatchers(HttpMethod.GET, "/api/quotes", "/api/quotes/**", "/api/invoices", "/api/invoices/**",
						"/api/reminders", "/api/effects", "/api/effects/**").hasAnyRole("ADMIN", "COMMERCIAL")
				// Les achats (coûts, dettes fournisseurs) et la fabrication : pas le commercial.
				.requestMatchers(HttpMethod.GET, "/api/purchases", "/api/purchases/**", "/api/supplier-invoices",
						"/api/supplier-invoices/**", "/api/manufacturing", "/api/manufacturing/**").hasAnyRole("ADMIN", "MAGASINIER")
				// Le reste (produits, stock, contacts, commandes et livraisons) : tout le monde, chacun en a besoin.
				.requestMatchers(HttpMethod.GET, "/api/**").authenticated()
				// Tout le reste est refusé : une nouvelle route d'écriture oubliée ici reste fermée par défaut.
				.anyRequest().denyAll())
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			// Un cookie part tout seul avec chaque requête, même si un AUTRE site la déclenche (attaque CSRF).
			// Parade : le serveur dépose un 2e cookie lisible (XSRF-TOKEN) ; Angular le recopie dans l'en-tête
			// X-XSRF-TOKEN. Un autre site ne peut pas lire ce cookie, donc ne peut pas fabriquer l'en-tête.
			// Exigé seulement quand on écrit AVEC le cookie de connexion (un en-tête Authorization, lui, ne part
			// jamais tout seul : un script ou un test qui l'utilise n'a pas besoin de CSRF).
			.csrf(csrf -> csrf.spa().requireCsrfProtectionMatcher(SecurityConfig::writesWithAuthCookie))
			.addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
			// APRÈS le contrôle CSRF : le cookie devient un en-tête Authorization pour la suite.
			// (Si on lisait le cookie directement comme un jeton « Bearer », Spring dispenserait ces requêtes
			// du contrôle CSRF, car il considère qu'un jeton Bearer ne peut pas venir d'un autre site.)
			.addFilterAfter(new CookieToHeaderFilter(), CsrfCookieFilter.class)
			.oauth2ResourceServer(rs -> rs.jwt(jwt -> jwt.jwtAuthenticationConverter(rolesFromToken())))
			.build();
	}

	private static final Set<String> READ_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

	private static boolean writesWithAuthCookie(HttpServletRequest request) {
		return !READ_METHODS.contains(request.getMethod()) && AuthCookie.read(request) != null;
	}

	// Routes ouvertes à tous : on n'y lit pas le cookie. Sinon un vieux cookie (expiré, ou signé avec une
	// ancienne clé) ferait refuser même la page de connexion avec un 401.
	private static final Set<String> PUBLIC_PATHS = Set.of("/api/auth/login", "/api/auth/logout", "/api/hello");

	// Le jeton peut venir de l'en-tête « Authorization: Bearer … » (scripts, tests) ou du cookie (navigateur).
	// Sans en-tête mais avec le cookie, on fait comme si l'en-tête était là.
	private static final class CookieToHeaderFilter extends OncePerRequestFilter {

		@Override
		protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
				throws ServletException, IOException {
			String token = AuthCookie.read(request);
			if (token == null || request.getHeader(HttpHeaders.AUTHORIZATION) != null
					|| PUBLIC_PATHS.contains(request.getRequestURI())) {
				chain.doFilter(request, response);
				return;
			}
			chain.doFilter(new HttpServletRequestWrapper(request) {
				@Override
				public String getHeader(String name) {
					return HttpHeaders.AUTHORIZATION.equalsIgnoreCase(name) ? "Bearer " + token : super.getHeader(name);
				}

				@Override
				public Enumeration<String> getHeaders(String name) {
					return HttpHeaders.AUTHORIZATION.equalsIgnoreCase(name)
							? Collections.enumeration(List.of("Bearer " + token)) : super.getHeaders(name);
				}
			}, response);
		}

	}

	// Spring ne crée le cookie XSRF-TOKEN que si quelqu'un lit le jeton CSRF : ce filtre le lit à chaque
	// requête, pour que le navigateur l'ait déjà avant sa première écriture.
	private static final class CsrfCookieFilter extends OncePerRequestFilter {

		@Override
		protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
				throws ServletException, IOException {
			CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
			if (token != null) {
				token.getToken();
			}
			chain.doFilter(request, response);
		}

	}

	// Le claim "role": "ADMIN" du jeton devient l'autorité ROLE_ADMIN, que hasRole("ADMIN") reconnaît.
	private JwtAuthenticationConverter rolesFromToken() {
		JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
		roles.setAuthoritiesClaimName("role");
		roles.setAuthorityPrefix("ROLE_");
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(roles);
		return converter;
	}

	@Bean
	JwtEncoder jwtEncoder() {
		return NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
	}

	@Bean
	JwtDecoder jwtDecoder(AppUserRepository users) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		// Les contrôles par défaut (expiration…) + la session encore valable pour cet utilisateur.
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefault(), new SessionValidator(users)));
		return decoder;
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

}

package dev.ledgerline.auth;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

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
				.requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/hello").permitAll()
				.requestMatchers("/api/users/**").hasRole("ADMIN")
				.requestMatchers("/api/dashboard").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.POST, "/api/products").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.POST, "/api/partners").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.POST, "/api/quotes", "/api/quotes/**").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.PUT, "/api/quotes/**").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.POST, "/api/orders/*/invoice", "/api/invoices/**").hasAnyRole("ADMIN", "COMMERCIAL")
				.requestMatchers(HttpMethod.POST, "/api/purchases", "/api/purchases/**").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.PUT, "/api/products/*/bom").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.POST, "/api/manufacturing", "/api/manufacturing/**").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.POST, "/api/stock/**").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.PUT, "/api/stock/**").hasAnyRole("ADMIN", "MAGASINIER")
				.requestMatchers(HttpMethod.GET, "/api/**").authenticated()
				// Tout le reste est refusé : une nouvelle route d'écriture oubliée ici reste fermée par défaut.
				.anyRequest().denyAll())
			// Le jeton voyage dans l'en-tête Authorization, pas dans un cookie : pas de session, et pas d'attaque CSRF possible.
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.csrf(csrf -> csrf.disable())
			.oauth2ResourceServer(rs -> rs.jwt(jwt -> jwt.jwtAuthenticationConverter(rolesFromToken())))
			.build();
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
	JwtDecoder jwtDecoder() {
		return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

}

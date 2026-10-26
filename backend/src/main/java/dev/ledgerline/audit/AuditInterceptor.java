package dev.ledgerline.audit;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// Un seul endroit voit passer toutes les écritures (POST, PUT, DELETE) : rien ne peut être oublié dans un service.
// Il note la requête APRÈS la réponse, avec son statut : 201 = fait, 409 = refusé par une règle métier, etc.
// Les refus de Spring Security (401, 403) s'arrêtent avant ce point et n'y figurent pas.
@Configuration
public class AuditInterceptor implements HandlerInterceptor, WebMvcConfigurer {

	// La connexion n'a pas encore d'utilisateur authentifié : AuthController dépose ici l'email tenté.
	public static final String ACTOR = AuditInterceptor.class.getName() + ".actor";

	// Optionnel : un test @WebMvcTest charge l'intercepteur sans la base de données, donc sans journal.
	private final ObjectProvider<AuditLog> log;

	public AuditInterceptor(ObjectProvider<AuditLog> log) {
		this.log = log;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/**");
	}

	@Override
	public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
		if (request.getMethod().equals("GET")) {
			return; // lire ne change rien : on ne trace que les écritures
		}
		log.ifAvailable(l -> l.record(actor(request), request.getMethod(), request.getRequestURI(), response.getStatus()));
	}

	private static String actor(HttpServletRequest request) {
		if (request.getAttribute(ACTOR) instanceof String email) {
			return email;
		}
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		return auth != null && auth.isAuthenticated() ? auth.getName() : "anonyme";
	}

}

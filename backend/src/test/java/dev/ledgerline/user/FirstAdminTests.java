package dev.ledgerline.user;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.SmartInitializingSingleton;

class FirstAdminTests {

	private final AppUserRepository users = mock(AppUserRepository.class);

	private final UserService userService = mock(UserService.class);

	@Test
	void createsTheAdminOnAnEmptyBaseBeforeTheWebServerStarts() {
		when(users.count()).thenReturn(0L);
		// SmartInitializingSingleton : appelé pendant le démarrage, avant que le serveur web accepte des requêtes.
		SmartInitializingSingleton first = new FirstAdmin(users, userService, "admin@ledgerline.example", "mot-de-passe-exemple");
		first.afterSingletonsInstantiated();
		verify(userService).create(new UserRequest("Administrateur", "admin@ledgerline.example", "mot-de-passe-exemple", AppUser.Role.ADMIN));
	}

	@Test
	void doesNothingWhenUsersAlreadyExist() {
		when(users.count()).thenReturn(1L);
		new FirstAdmin(users, userService, "admin@ledgerline.example", "mot-de-passe-exemple").afterSingletonsInstantiated();
		verify(userService, never()).create(any());
	}

	@Test
	void doesNothingWithoutAPassword() {
		when(users.count()).thenReturn(0L);
		new FirstAdmin(users, userService, "admin@ledgerline.example", "").afterSingletonsInstantiated();
		verify(userService, never()).create(any());
	}

}

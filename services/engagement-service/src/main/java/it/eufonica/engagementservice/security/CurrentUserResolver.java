package it.eufonica.engagementservice.security;

import it.eufonica.engagementservice.exception.EngagementErrorReason;
import it.eufonica.engagementservice.model.AppUser;
import it.eufonica.engagementservice.repository.AppUserRepository;
import it.eufonica.exception.client.NotFoundException;
import it.eufonica.security.CurrentCallerProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component @RequiredArgsConstructor @Slf4j
public class CurrentUserResolver {
    // Repository
    private final AppUserRepository userRepository;

    // Utility & Mappers
    private final CurrentCallerProvider currentCaller;

    /**
     * Retrieves the application user associated with the current security context, if any.
     *
     * <p>Unlike {@link #getCurrentUser()}, this method does not throw when the caller is
     * anonymous (no subject forwarded by the gateway): it is meant for endpoints that can
     * be accessed both by authenticated and anonymous callers.
     *
     * @return an {@link Optional} containing the {@link AppUser} of the current caller,
     * or empty if the caller is anonymous
     * @throws NotFoundException if a subject is present but the caller's local AppUser
     * projection hasn't been synced yet
     */
    public Optional<AppUser> findCurrentUser() {
        return currentCaller.findSub()
                .map(callerSub -> userRepository.findBySub(callerSub)
                        .orElseThrow(
                                () -> new NotFoundException("User could not be found.", EngagementErrorReason.USER_NOT_YET_SYNCED)
                        ));
    }

    /**
     * Retrieves the application user associated with the current security context.
     *
     * @return the {@link AppUser} of the currently authenticated caller
     * @throws NotFoundException if the caller's local AppUser projection hasn't been synced yet
     */
    public AppUser getCurrentUser() {
        String callerSub = currentCaller.getSub();

        AppUser found = userRepository.findBySub(callerSub)
                .orElseThrow(
                        () -> new NotFoundException("User could not be found.", EngagementErrorReason.USER_NOT_YET_SYNCED)
                );

        log.debug("Current user found. userId={}", found.getId());
        return found;
    }
}
package com.example;

import io.micronaut.core.async.publisher.Publishers;
import io.micronaut.security.authentication.AuthenticationResponse;
import io.micronaut.security.oauth2.endpoint.authorization.state.State;
import io.micronaut.security.oauth2.endpoint.token.response.OauthAuthenticationMapper;
import io.micronaut.security.oauth2.endpoint.token.response.TokenResponse;
import jakarta.inject.Named;
import jakarta.inject.Singleton;
import org.reactivestreams.Publisher;

/**
 * Minimal {@link OauthAuthenticationMapper} named {@code "microsoft"}.
 *
 * <p>Providing this bean (together with the {@code micronaut.security.oauth2.clients.microsoft.*}
 * configuration) is what causes {@code micronaut-security-oauth2} to create a
 * {@code DefaultOauthClient} and, in turn, a {@code DefaultOauthController}. That controller
 * registers the real {@code GET/POST /oauth/callback/microsoft} routes whose body-binding triggers
 * the bug.</p>
 */
@Named("microsoft")
@Singleton
public class MicrosoftAuthenticationMapper implements OauthAuthenticationMapper {

    @Override
    public Publisher<AuthenticationResponse> createAuthenticationResponse(TokenResponse tokenResponse,
                                                                          State state) {
        return Publishers.just(AuthenticationResponse.success("test-user"));
    }
}

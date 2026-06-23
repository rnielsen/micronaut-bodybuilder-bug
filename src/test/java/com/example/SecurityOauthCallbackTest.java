package com.example;

import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyRequestEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyResponseEvent;
import io.micronaut.function.aws.proxy.MockLambdaContext;
import io.micronaut.function.aws.proxy.payload1.ApiGatewayProxyRequestEventFunction;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Demonstrates the bug end-to-end against the REAL OAuth2 callback controller registered by
 * {@code micronaut-security-oauth2} (no hand-written controller involved).
 *
 * <p>The {@code microsoft} client configuration in {@code application.yml} plus the
 * {@link MicrosoftAuthenticationMapper} bean cause the library to register
 * {@code GET/POST /oauth/callback/microsoft}, handled by
 * {@code io.micronaut.security.oauth2.routes.DefaultOauthController#callback(HttpRequest)}.</p>
 *
 * <p>A browser "authorization code" redirect is a GET with no body and no Content-Length header
 * (contentLength == -1). Instead of binding an empty body and proceeding, the request fails during
 * body binding with HTTP 400 {@code "Error decoding request body: Empty body"}.</p>
 */
@MicronautTest(startApplication = false)
class SecurityOauthCallbackTest {

    @Inject
    ApiGatewayProxyRequestEventFunction handler;

    private APIGatewayProxyResponseEvent invoke(String httpMethod, String path, Map<String, String> headers) {
        APIGatewayProxyRequestEvent request = new APIGatewayProxyRequestEvent();
        request.setHttpMethod(httpMethod);
        request.setPath(path);
        request.setHeaders(headers);
        request.setRequestContext(new APIGatewayProxyRequestEvent.ProxyRequestContext());
        return handler.handleRequest(request, new MockLambdaContext());
    }

    /**
     * The GET browser redirect to the real OAuth2 callback. Expected: the request reaches the
     * callback controller (it should NOT fail during body binding). Actual (the bug): HTTP 400
     * {@code "Error decoding request body: Empty body"}.
     *
     * <p>This test currently FAILS, demonstrating the bug.</p>
     */
    @Test
    void getCallbackShouldNotFailBodyBinding() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Host", "localhost");
        // No Content-Type and no Content-Length, exactly like a real browser redirect.

        APIGatewayProxyResponseEvent response =
                invoke("GET", "/oauth/callback/microsoft", headers);

        System.out.println("GET /oauth/callback/microsoft -> " + response.getStatusCode() + " : " + response.getBody());

        String body = response.getBody() == null ? "" : response.getBody();
        assertFalse(body.contains("Error decoding request body"),
                "Body binding failed for a body-less GET. Status=" + response.getStatusCode() + " body=" + body);
    }

    /**
     * Contrast: a POST callback (OAuth "form_post" response mode) carries a form-encoded body, so
     * {@code DefaultBodyBuilder} takes the form-submission branch and never tries to decode an empty
     * body. Body binding succeeds and the request reaches the controller (which here rejects the
     * {@code error=access_denied} response without any network/token-exchange call).
     *
     * <p>This test passes, showing the failure is specific to the body-less GET.</p>
     */
    @Test
    void postCallbackBindsBodyAndReachesController() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Host", "localhost");
        headers.put("Content-Type", "application/x-www-form-urlencoded");

        APIGatewayProxyRequestEvent request = new APIGatewayProxyRequestEvent();
        request.setHttpMethod("POST");
        request.setPath("/oauth/callback/microsoft");
        request.setHeaders(headers);
        request.setRequestContext(new APIGatewayProxyRequestEvent.ProxyRequestContext());
        request.setBody("error=access_denied&error_description=denied");

        APIGatewayProxyResponseEvent response = handler.handleRequest(request, new MockLambdaContext());

        System.out.println("POST /oauth/callback/microsoft -> " + response.getStatusCode() + " : " + response.getBody());

        String body = response.getBody() == null ? "" : response.getBody();
        assertFalse(body.contains("Error decoding request body"),
                "POST body binding unexpectedly failed. Status=" + response.getStatusCode() + " body=" + body);
    }
}

# Micronaut bug reproduction: `DefaultBodyBuilder` fails on a body-less request when `Content-Length` is absent (`contentLength == -1`)

## Summary

When a Micronaut **servlet** application (here via the **AWS API Gateway proxy** runtime) receives
a request that has **no body** and **no `Content-Length` header**, binding fails with HTTP 400:

```
Error decoding request body: Empty body
```

This reproduction triggers the failure through the **real, unmodified OAuth2 callback controller**
shipped by `micronaut-security-oauth2`
(`io.micronaut.security.oauth2.routes.DefaultOauthController#callback`). No application controller is
involved — only library code plus configuration.

The callback handler is:

```java
// io.micronaut.security.oauth2.routes.OauthController
Publisher<MutableHttpResponse<?>> callback(HttpRequest<Map<String, Object>> request);
```

`micronaut-security-oauth2` registers this single `callback` route for **both GET and POST**
(see `OauthRouteBuilder`). The POST (OAuth `form_post` response mode) carries a form body and works.
The GET (the standard "authorization code" browser redirect carrying `?code=...&state=...`) has no
body and **no `Content-Length` header**, and it fails with HTTP 400 during body binding — before the
controller ever runs.

## Root cause

`io.micronaut.servlet.http.DefaultBodyBuilder#buildBody` only treats `contentLength == 0` as
"no body":

```java
if (request.getContentLength() == 0) {
    return null;
}
```

Because the handler parameter is `HttpRequest<Map<String, Object>>`,
`DefaultBodyBuilder.resolveBodyType(...)` resolves the body type to `Map<String, Object>` and the
builder attempts to decode the request body. A GET browser redirect has **no `Content-Length`
header**, so `HttpRequest#getContentLength()` returns **`-1`**, not `0`. The method therefore falls
through and tries to read the (absent) body. In the AWS proxy runtime the body input-stream supplier
throws `ApiGatewayServletRequest.EmptyBodyException` (a subclass of `IOException`, **not**
`EOFException`). Only `EOFException` is mapped to "no content":

```java
try (InputStream inputStream = bodySupplier.call()) {
    ...
} catch (EOFException e) {
    // no content
    return null;
} catch (Exception e) {
    throw new CodecException("Error decoding request body: " + e.getMessage(), e);
}
```

So `EmptyBodyException` is wrapped into `CodecException: Error decoding request body: Empty body`,
surfacing as HTTP 400.

## Expected behaviour

A request with no body should bind an empty/`null` body regardless of whether the absence is
signalled by `Content-Length: 0` or by the `Content-Length` header being absent
(`contentLength == -1`). The GET callback should reach the controller, exactly as the POST does.

## Suggested fix

In `DefaultBodyBuilder#buildBody`, treat an unknown/absent length the same as zero, e.g.:

```java
if (request.getContentLength() <= 0) {
    return null;
}
```

and/or also catch the empty-body case (treat `ApiGatewayServletRequest.EmptyBodyException` like
`EOFException` and return `null`).

## How to reproduce

```bash
mvn test
```

`SecurityOauthCallbackTest` invokes the real library callback route twice:

| Test | Request | Result |
| --- | --- | --- |
| `postCallbackBindsBodyAndReachesController` | POST with a form-encoded body | ✅ body binds; reaches the controller (returns 400 "Bad Request" for the `error=access_denied` OAuth response — **not** a body-decoding error) |
| `getCallbackShouldNotFailBodyBinding` | GET, no body, **no `Content-Length`** | ❌ **HTTP 400** `Error decoding request body: Empty body` (the bug) |

`getCallbackShouldNotFailBodyBinding` asserts that body binding must not fail and therefore
**currently fails**, demonstrating the bug:

```
GET  /oauth/callback/microsoft -> 400 : {... "Error decoding request body: Empty body" ...}
POST /oauth/callback/microsoft -> 400 : {... "Bad Request" ...}   (reached the controller; no decode error)
```

### What makes the real library route appear

To get `micronaut-security-oauth2` to instantiate `DefaultOauthClient` + `DefaultOauthController`
(and thus register `GET/POST /oauth/callback/microsoft`) the reproduction provides:

- `src/main/resources/application.yml` — a `microsoft` OAuth client with `authorization.url`,
  `token.url`, and cookie authentication (so a `RedirectingLoginHandler` exists).
- `MicrosoftAuthenticationMapper` — an `@Named("microsoft") OauthAuthenticationMapper` bean (the
  `DefaultOauthClient` is `@EachBean(OauthAuthenticationMapper.class)`).
- Dependencies `micronaut-security-oauth2`, `micronaut-security-jwt`, `micronaut-http-client`
  (the OAuth client pulls in an `HttpClientRegistry`), and `snakeyaml` (to parse `application.yml`).

No network access is required: the failure happens during request body binding, before any token
exchange.

## Versions

- Micronaut Platform (BOM / parent): `5.0.2`
- `micronaut-servlet-core`: `6.0.0`
- `micronaut-function-aws-api-proxy`: `5.0.0`
- `micronaut-security-oauth2`: `5.0.0`
- Java: 25

## Notes

This is the bug that the `PicassoBodyBuilder` class (a `@Replaces(DefaultBodyBuilder.class)` subclass
that returns `null` for the affected GET path) works around in our application. The workaround has to
be scoped narrowly to GET requests on the callback path, because broadening it to all `-1`
content-length requests would break legitimate body-less POST controller tests that expect a
"Required Body not specified" binding error.

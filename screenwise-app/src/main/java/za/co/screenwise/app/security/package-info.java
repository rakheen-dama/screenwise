/**
 * Who is calling and what they may do. The client API is an OAuth2 resource server (ADR 0010):
 * JWTs validated locally ({@code ApiTokens}), a route table by method, path and scope ({@code
 * ApiAccess}), and after Spring Security three filters on {@code /v1/*}: the client id, the rate
 * limits and the body cap. The console has its own chain ({@code ConsoleAccess}). Public API:
 * {@link za.co.screenwise.app.security.ClientId}, which a controller reads as a request attribute.
 */
@NullMarked
package za.co.screenwise.app.security;

import org.jspecify.annotations.NullMarked;

/**
 * Who is calling. Skeleton (T-012): a static bearer token per client from {@code screenwise.clients},
 * checked by a servlet filter on {@code /v1/*}. T-036 replaces it with OAuth2. Public API: {@link
 * za.co.screenwise.app.security.ClientId}, which a controller reads as a request attribute.
 */
@NullMarked
package za.co.screenwise.app.security;

import org.jspecify.annotations.NullMarked;

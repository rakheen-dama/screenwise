/**
 * The admin console (ADR 0004): Thymeleaf pages with htmx fragments behind form login. Reviewers
 * clear the human review queue; lexicon editors add terms through {@link
 * za.co.screenwise.app.lexicon.LexiconEditor}. Unlike the client API, the console is operator-wide:
 * a reviewer serves every client, so queue reads span clients, and every write copies {@code
 * client_id} from the stored row it acts on, never from the request.
 */
@NullMarked
package za.co.screenwise.app.admin;

import org.jspecify.annotations.NullMarked;

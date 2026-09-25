package za.co.screenwise.app.lexicon;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Whether the console may add a lexicon term and activate it at once, with no second approver and
 * no replay check. Off by default: docs/standards/security.md requires two-person approval, which
 * arrives in T-042. Only the {@code e2e} profile switches it on; a developer may in prof-dev.
 *
 * @param activateImmediately true to allow the skeleton's one-step add
 */
// SKELETON: completed by T-042 (DRAFT, review and two-person activation replace this switch)
@ConfigurationProperties("screenwise.console.lexicon")
record LexiconConsoleProperties(@DefaultValue("false") boolean activateImmediately) {}

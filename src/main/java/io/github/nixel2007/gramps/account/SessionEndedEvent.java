package io.github.nixel2007.gramps.account;

/**
 * Gramps Web has ended the session of this person, for example after a new password.
 * Whatever was allowed during the session is over too.
 */
public record SessionEndedEvent(String username) {
}

package org.synyx.urlaubsverwaltung.sicknote.sicknote;

import java.time.Instant;
import java.util.UUID;

/**
 * A person submitted a sick note, it waits for the office to accept it.
 */
public record SickNoteSubmittedEvent(UUID id, Instant createdAt, SickNote sickNote) {

    public static SickNoteSubmittedEvent of(SickNote sickNote) {
        return new SickNoteSubmittedEvent(UUID.randomUUID(), Instant.now(), sickNote);
    }
}

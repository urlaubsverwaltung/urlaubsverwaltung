package org.synyx.urlaubsverwaltung.person;

import java.time.Instant;

/**
 * A person became external or internal, see {@link Person#isExternal()}.
 *
 * @param personId  the id of the person
 * @param external  whether the person is external now
 * @param createdAt when the change happened
 */
public record PersonExternalChangedEvent(Long personId, boolean external, Instant createdAt) {
}

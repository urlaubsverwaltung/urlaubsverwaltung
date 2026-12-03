package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.synyx.urlaubsverwaltung.person.Person;

import java.time.LocalDate;

/**
 * Keeps the applications of company closures with an absence type in line with the closures: every active person
 * gets an allowed application for their work days of the occurrences in the current and the next year.
 */
public interface CompanyClosureApplicationService {

    /**
     * Syncs the applications of all active persons for one closure, e.g. after it was saved. Cancels applications that
     * no longer match from today on.
     *
     * @param closureId  identifies the closure
     * @param modifier   person who saved the closure, applier and canceller of the changed applications
     * @param createFrom first day to create missing applications for: 1 January of the current year when the save gave
     *                   a version a type, today otherwise
     */
    void syncEntry(Long closureId, Person modifier, LocalDate createFrom);

    /**
     * Syncs the applications of all active persons for all closures with an absence type from today on.
     */
    void syncAll();

    /**
     * Syncs the applications of one person for all closures with an absence type. Does nothing for an inactive person.
     *
     * @param createFrom first day to create missing applications for
     * @param cancelFrom first day to cancel applications that no longer match
     */
    void syncPerson(Person person, LocalDate createFrom, LocalDate cancelFrom);
}

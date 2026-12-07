package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.person.Person;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Keeps the applications of company closures with an absence type in line with the closures: every active person
 * gets an allowed application for their work days of the occurrences in the current and the next year.
 */
public interface CompanyClosureApplicationService {

    /**
     * Syncs the applications of all active persons for one closure, e.g. after it was saved. Cancels applications that
     * no longer match from today on. Meant for a transaction of its own: it clears the persistence context before each
     * person, so a caller in the same transaction must not hold entities it still changes.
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
     * @param cancelFrom first day to cancel applications that no longer match. Before the current year, e.g. the start
     *                   of a sick note entered after the new year, it also shrinks the applications of the occurrence
     *                   containing it, without creating days there.
     */
    void syncPerson(Person person, LocalDate createFrom, LocalDate cancelFrom);

    /**
     * Names the persons whose vacation days do not suffice for the applications a save of the closure creates, without
     * creating them. Nothing for a closure without a type.
     *
     * @param resultingEntry the closure as it is after the save, without an id if it is new
     * @param createFrom     first day to create missing applications for, as of {@link #syncEntry}
     */
    List<Shortfall> shortfalls(CompanyClosureEntry resultingEntry, LocalDate createFrom);

    /**
     * @param neededDays    work days of the applications to create in the year
     * @param remainingDays vacation days left in the year, as shown on the account page
     */
    record Shortfall(Person person, int year, BigDecimal neededDays, BigDecimal remainingDays) {
    }

    /**
     * Tells for the current and the next year who got the applications of the closure and who has none because the
     * office cancelled one.
     *
     * @return the years with applications or exceptions, the earlier first
     */
    List<YearSummary> summaries(Long closureId);

    /**
     * @param personsWithApplications persons with at least one active application of the occurrence
     */
    record YearSummary(int year, int personsWithApplications, List<ExceptionLink> exceptions) {
    }

    record ExceptionLink(String personName, Long applicationId) {
    }
}

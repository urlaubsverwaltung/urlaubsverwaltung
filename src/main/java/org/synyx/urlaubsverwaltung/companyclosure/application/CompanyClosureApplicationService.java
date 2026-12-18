package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.person.Person;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Keeps the applications of company closures with an absence type in line with the closures: every active person
 * that is not excluded from a closure gets an allowed application for their work days of the occurrences in the current
 * and the next year.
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
     * @param createFrom   first day to create missing applications for
     * @param cancelFrom   first day to cancel applications that no longer match. The applications of occurrences
     *                     started before the current year that close a day from it to {@code changedUntil}, e.g. of a
     *                     sick note entered after the new year, are shrunk too, without creating days before
     *                     {@code createFrom}. The other occurrences started before the current year are left as they are.
     * @param changedUntil last day of the change, e.g. the end of a sick note, not before {@code cancelFrom}
     */
    void syncPerson(Person person, LocalDate createFrom, LocalDate cancelFrom, LocalDate changedUntil);

    /**
     * Tells for every person and year how many vacation days the applications a save of the closure creates need and
     * how many the person has, without creating them. Nothing for a closure without a type.
     *
     * @param resultingEntry the closure as it is after the save, without an id if it is new
     * @param createFrom     first day to create missing applications for, as of {@link #syncEntry}
     * @return the persons and years the save creates applications for, by name and year
     */
    List<Impact> impact(CompanyClosureEntry resultingEntry, LocalDate createFrom);

    /**
     * @param availableDays vacation days left in the year, as shown on the account page, plus those of the applications
     *                      the save cancels. For a year without an account, those of the account the next application
     *                      creates from the previous year.
     * @param neededDays    work days of the applications to create in the year
     * @param projected     whether the year has no account yet, so the available days are those of the account to create
     */
    record Impact(Person person, int year, BigDecimal availableDays, BigDecimal neededDays, boolean projected) {

        public BigDecimal daysLeftAfter() {
            return availableDays.subtract(neededDays);
        }

        public boolean isShort() {
            return daysLeftAfter().signum() < 0;
        }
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
